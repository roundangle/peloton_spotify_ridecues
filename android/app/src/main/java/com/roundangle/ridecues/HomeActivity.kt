package com.roundangle.ridecues

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.webkit.WebResourceErrorCompat
import android.webkit.WebView
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/**
 * The tablet's home screen. Shows the Ride Cues page (bundled in assets/web) full screen and feeds it
 * live bike data. The page is served from https://appassets.androidplatform.net so it is a secure
 * origin: presets load with fetch(), localStorage persists, and Spotify sign-in can redirect back here.
 */
class HomeActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var sensor: BikeSensor
    private val main = Handler(Looper.getMainLooper())
    private var latest: BikeReading? = null
    private var pushed: BikeReading? = null

    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
        .build()

    /** Sends the newest reading to the page at most every PUSH_MS, however often the bike reports. */
    private val pusher = object : Runnable {
        override fun run() {
            val r = latest
            if (r != null && r !== pushed && isOurPage()) {
                pushed = r
                web.evaluateJavascript(
                    "window.rcBike&&rcBike(${r.cadenceRpm},${r.resistance},${"%.1f".format(java.util.Locale.US, r.powerWatts)})", null)
            }
            main.postDelayed(this, PUSH_MS)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0d1220"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            // Page console output goes to logcat (Warn level, since the tablet hides Info).
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    // sourceId without its query string: after Spotify sign-in it carries the one-time auth code
                    Log.w(TAG, "page ${m.messageLevel()}: ${m.message()} (${m.sourceId().substringBefore('?')}:${m.lineNumber()})")
                    return true
                }

                // Spotify's Web Playback SDK needs Widevine DRM ("protected media"). Grant only that, and only
                // to our page and Spotify's player origin; deny everything else (camera, mic, ...).
                override fun onPermissionRequest(request: PermissionRequest) {
                    val host = request.origin?.host
                    val wanted = request.resources.toList()
                    Log.w(TAG, "permission request from $host: $wanted")
                    if (host in DRM_HOSTS && PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID in wanted) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
                    } else {
                        request.deny()
                    }
                }
            }
            webViewClient = object : WebViewClientCompat() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    assetLoader.shouldInterceptRequest(request.url)

                // WebView doesn't run shouldInterceptRequest for server redirects, so when Spotify's sign-in
                // redirects back to our origin the request would go to real DNS and fail. Restart it as a
                // fresh navigation, which the asset loader does serve.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (request.isForMainFrame && request.isRedirect && request.url.host == HOST) {
                        Log.w(TAG, "re-loading redirect to our origin")
                        view.loadUrl(request.url.toString())
                        return true
                    }
                    return false
                }

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    pageFailed = false
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceErrorCompat) {
                    if (request.isForMainFrame) {
                        pageFailed = true
                        Log.w(TAG, "page failed to load: ${request.url.host}${request.url.path}")
                    }
                }

                override fun onPageFinished(view: WebView, url: String) {
                    pushed = null
                    lastStatus?.let { pushStatus(it) }
                }
            }
        }

        // Buttons in the page call RideCuesNative.postMessage(...). Only our own origin gets this object,
        // so pages such as Spotify's sign-in can't use it.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web, "RideCuesNative", setOf(ORIGIN)) { _, message, _, _, _ ->
                when (message.data) {
                    "openPeloton" -> openPeloton()
                    "openSettings" -> startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        } else {
            Log.w(TAG, "WebView lacks WEB_MESSAGE_LISTENER; Peloton/Settings buttons hidden")
        }

        setContentView(web)
        dimSystemBars()
        web.loadUrl(START_URL)

        sensor = BikeSensor(this, { latest = it }, ::pushStatus)
    }

    private var lastStatus: String? = null
    private var pageFailed = false
    private fun pushStatus(text: String) {
        lastStatus = text
        Log.w(TAG, "bike status: $text") // the tablet hides Info-level logs, so diagnostics use Warn
        if (::web.isInitialized && isOurPage()) {
            web.evaluateJavascript("window.rcBikeStatus&&rcBikeStatus(${JSONObject.quote(text)})", null)
        }
    }

    private fun isOurPage() = web.url?.startsWith(ORIGIN) == true

    override fun onStart() {
        super.onStart()
        sensor.start()
        main.post(pusher)
    }

    override fun onStop() {
        main.removeCallbacks(pusher)
        sensor.stop()
        super.onStop()
    }

    /** As the home screen, Back should only step back inside the page (e.g. after Spotify sign-in). */
    @Deprecated("Activity.onBackPressed is fine for this minSdk 30 app")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack()
    }

    /** Pressing Home while already home lands here. Go back to the Ride Cues page if we wandered off
     *  (e.g. Spotify's sign-in) or the page failed to load; otherwise leave it alone so a ride keeps going. */
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (!isOurPage() || pageFailed) web.loadUrl(START_URL)
    }

    private fun dimSystemBars() {
        // Keep the Peloton nav bar visible: it holds Home and Back. Only dim it.
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LOW_PROFILE
    }

    private fun openPeloton() {
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(PELOTON_PACKAGE, PELOTON_LAUNCHER))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't open Peloton: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val TAG = "RideCues"
        private const val PUSH_MS = 200L
        const val HOST = "appassets.androidplatform.net"
        private val DRM_HOSTS = setOf(HOST, "sdk.scdn.co")
        const val ORIGIN = "https://$HOST"
        val START_URL: String = Uri.parse("$ORIGIN/assets/web/index.html").toString()
        const val PELOTON_PACKAGE = "com.peloton.launcher"
        const val PELOTON_LAUNCHER = "com.peloton.launcher.LauncherActivity"
    }
}
