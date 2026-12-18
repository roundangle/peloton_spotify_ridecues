# Peloton Bike tablet sideload: handoff

> **Repo layout (since 2026-12-15):** this Android app now lives in `android/` of the **peloton_spotify_ridecues** repo. The page at the repo root (`index.html` + `presets/`) is the single source: GitHub Pages serves it to phones, and the Android build copies it into the APK (`bundleWebPage` task in `android/app/build.gradle.kts`). There is no copy inside `android/` to keep in sync. Tablet-only features switch off in a normal browser (`IN_APP` / `body.bike`). The old standalone `Just_Vibes/Peloton` repo is superseded; its history is merged here.
>
> Build: `cd android && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :app:assembleDebug` (needs `android/local.properties` with `sdk.dir=/opt/homebrew/share/android-commandlinetools`). Install: `adb install -r android/app/build/outputs/apk/debug/app-debug.apk`.
>
> Connecting: turn on Wireless debugging on the tablet (Developer options); the port changes after each reboot, so read IP & Port off that screen and run `adb connect <IP>:<port>`. The Mac is already paired, so no new code is needed unless "Paired devices" no longer lists it. **If `adb connect` says "No route to host" while the tablet is clearly online** (`ping` and `nc -vz <IP> <port>` succeed), the adb background server has lost Local Network access, typically after VS Code or the terminal was relaunched. Fix: `adb kill-server && adb start-server`, then connect again.

Goal: sideload a browser and Grupetto onto an **original Peloton Bike tablet** using adb from a Mac. We're now doing this **over Wi-Fi (wireless debugging)**, not USB.

## Ground rules (from the original request)

- Install Android platform-tools if missing.
- Start read-only: confirm the device with `adb devices`, then report the Android version and CPU architecture.
- Then recommend a compatible browser, and install it and Grupetto from their **official releases**.
- **Don't** root, unlock the bootloader, flash anything, or uninstall/disable Peloton packages.
- **Show each command that changes the tablet and wait for an explicit OK** before running it.

## Status as of 2026-12-15

Nothing has been changed on the tablet beyond turning on USB debugging and Wireless debugging. **Pairing has not succeeded yet**, so the tablet doesn't trust any Mac.

### Session 3: Mac Studio, Wi-Fi (connected)
- The Mac Studio (192.168.4.26 Ethernet / .173 Wi-Fi) reaches the tablet fine, with no permission issue.
- The first pairing succeeded, but the connect port shown (40125) refused connections. **Fix: turn Wireless debugging off and on, pair again, and connect immediately** (connected at 192.168.4.102:35133). The connect service isn't always advertised over mDNS, so read the port off the tablet's Wireless debugging screen.
- Device: Peloton `PLTN-RB1VQ`, **Android 11 (API 30)**, patch 2022-10-05, build RQ.260424.C, **arm64-v8a only** (no 32-bit ABIs), 1920x1080 @ 240dpi, 7.5 GB free. No browser is installed; only the WebView (127.0.6533.9).
- Browser choice: **Firefox for Android 162.0.1, arm64-v8a**, from archive.mozilla.org (downloaded, SHA-256 `60e24dec0e021c3e06cf6d33b3ac82bad2e8cbf5bae618ee2cf50b673f5a7600`; Mozilla publishes no checksum file for it).
- **Grupetto:** the repo is `selalipop/grupetto`. Its only release, v0.0.1 (2022), predates PR #10 (merged 2025-09-17), which adds support for original (v1) bikes on the current Peloton OS: "the old sensor service isn't there anymore on the latest update". So the official release probably won't show sensor data on this bike, and the fix exists only in source on `main`.

### Session 3 (cont.): new direction, a custom home app
- Goals: a custom app that combines the user's ridecues page (github.com/roundangle/peloton_spotify_ridecues; a single `index.html` with workout scripts, presets and Spotify Web API controls) with live bike metrics. The tablet should **boot straight into it**. Spotify playing from the tablet's speakers comes later.
- **No browser or Grupetto install needed.** Grupetto has no license file, so write our own code; use it only as a protocol reference.
- **Sensor access works without root:** `com.onepeloton.affernetservice/.AffernetService` is `exported=true, permission=null`. Bind with action `com.onepeloton.affernetservice.IV1Interface` and package `com.onepeloton.affernetservice`. Interface descriptor `com.onepeloton.affernetservice.IV1Interface`; register callback = transaction 1, unregister = 2 (args: interface token, callback binder, client name string). The callback descriptor is `com.onepeloton.affernetservice.IV1Callback`: code 1 = onSensorDataChange(int hasData, BikeData parcel), 2 = onSensorError(long), 3 = onCalibrationStatus(int, int, long). BikeData includes rpm, power, current/target resistance, and more. (The older `onepeloton.permission.ACCESS_SENSOR_SERVICE` is signature-level, so it's unusable.)
- Mac toolchain: `openjdk@17`, `gradle`, `android-commandlinetools` (SDK at `/opt/homebrew/share/android-commandlinetools`, platform 36, build-tools 36.x). Build with `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :app:assembleDebug`. AGP 9.5.3, Gradle 9.9.4, built-in Kotlin.
- **Placeholder home app installed** (`com.roundangle.ridecues/.HomeActivity`, debug-signed with this Mac's debug key) and **set as default home** with `cmd package set-home-activity`. Confirmed as the resumed activity. Buttons: Open Peloton (`com.peloton.launcher/.LauncherActivity`) and Android Settings.
- **Reboot test passed:** the tablet boots straight into Ride Cues; Peloton doesn't reset the default home screen.
- **Live sensor data confirmed:** cadence, resistance and power match pedaling and the knob. The bike pushes many readings a second. Power arrives in centiwatts.
- **v0.3 installed (the real app):** `HomeActivity` is a full-screen WebView showing the bundled page (then `app/src/main/assets/web/index.html`, now the repo-root `index.html`), served by `WebViewAssetLoader` at `https://appassets.androidplatform.net/assets/web/index.html`. That page is a modified copy of ridecues commit `1711ad9` (2026-11-20).
  - Native → page: `rcBike(cad, res, watts)` every 200 ms, and `rcBikeStatus(text)`.
  - Page → native: `RideCuesNative.postMessage('openPeloton' | 'openSettings')` via `addWebMessageListener`, restricted to our origin.
  - Page additions, active only when bike data arrives (`body.bike`): live values in the tiles with target ✓/↑/↓; a stats strip with power, output kJ, speed mph (ihaque formula), distance, avg power and on-target %; a ride summary at the finish; a live bike line on setup. Single-value targets count as hit within ±2.
  - Spotify works inside the app (connected 2026-12-15). The same Spotify developer app (Client ID `17e70fd2…`) now has two redirect URIs: `https://roundangle.github.io/peloton_spotify_ridecues/` for the phone web app, and `https://appassets.androidplatform.net/assets/web/index.html` for the tablet app. Sign-in happens inside the WebView (email + 2FA code worked).
  - v0.3.1 fixes: SVG icons replace ✓↑↓ (the tablet has no font with those glyphs; only Roboto + NotoColorEmoji); `#app` is pinned to 100% height, so the ride screen no longer opens scrolled; target tolerance for single-value targets is ±5 rpm cadence and ±3 resistance (`TOL` in index.html); ranges are exact.
  - v0.3.2 fix: WebView doesn't call `shouldInterceptRequest` for server redirects, so Spotify's 302 back to our origin went to real DNS (`ERR_NAME_NOT_RESOLVED`). `shouldOverrideUrlLoading` now restarts main-frame redirects to our host as a fresh `loadUrl`. Home also reloads the page if the last main-frame load failed. Spotify connect confirmed working after this.
  - Debugging tip: debug builds expose the WebView over adb. Run `adb forward tcp:9222 localabstract:webview_devtools_remote_$(adb shell pidof com.roundangle.ridecues)`, then `curl localhost:9222/json` shows the current page URL (or open chrome://inspect).
  - Logs: the tablet's `log.tag` is W, so app diagnostics and page console output use `Log.w` under tags `RideCues` / `RideCuesSensor`.
- **v0.4: Spotify plays from the tablet's speakers (confirmed 2026-12-15).** Inside the app, the page loads Spotify's Web Playback SDK, so the tablet becomes a Spotify Connect device named **"Peloton Bike"**. "Play on this tablet" (Spotify card, and the speaker button on the ride screen) transfers playback with `PUT /me/player`. You can also pick "Peloton Bike" from the phone's Spotify Connect menu.
  - Needs Premium, plus the scopes `streaming user-read-email user-read-private` (added to `SCOPES`; older tokens need one Reconnect, and the page says so).
  - Widevine works in the tablet's AOSP WebView (127) only because `onPermissionRequest` grants `RESOURCE_PROTECTED_MEDIA_ID` to our origin and `sdk.scdn.co`; everything else is denied. Probed via the DevTools protocol: AAC/cenc key access and MediaKeys OK; webm/vorbis unsupported.
  - v0.4.1 (built, installed on next update): page console log lines no longer include the URL query, which held Spotify's one-time auth code.
  - Handy for testing page JS on the tablet: `adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>`, then send `Runtime.evaluate` over the page's `webSocketDebuggerUrl` (Python `websockets` is in the user's site-packages, so run it without `-I`). Consider merging the page's live-data additions back into the ridecues repo; they do nothing in a normal browser.
- **v0.5 (2026-12-18, page-only changes):** the ride screen's speaker button is now a toggle: lit while Spotify plays on the tablet; tapping it again moves playback back to the device it came from (or another online phone/computer, never a speaker or TV), or pauses the tablet if none is online. Cadence/resistance tiles size their numbers to the tile's own height (container query units), so they no longer run under the stats strip. Presets are now Profile × Length (20/30 min); `presets/presets.json` entries are `{ "profile", "file" }`.
- Undo: `adb shell cmd package set-home-activity com.peloton.launcher/.LauncherActivity`, or `adb uninstall com.roundangle.ridecues`.

### Session 1: Mac Studio, USB (blocked)
- platform-tools installed via `brew install --cask android-platform-tools` (adb 1.0.41 / 37.0.3).
- The tablet never showed up on USB at all (not in `adb devices`, `system_profiler SPUSBHostDataType` or `ioreg`). It was connected through a chain of hubs. This was a cable/hub problem, and the USB route has been dropped.

### Session 2: laptop, Wi-Fi (blocked by a macOS permission, now understood)
- platform-tools installed on the laptop too.
- **The tablet has Developer options → Wireless debugging**, which means it runs **Android 11 or later**. Confirm this with getprop once connected.
- The laptop found the tablet's pairing service over mDNS. The tablet's IP was **192.168.4.102**. The eero router assigns IPs, so this could change.
- Every `adb pair` failed with `error: protocol fault (couldn't read status message)`, even with fresh codes and the right port.
- **Root cause: macOS Local Network privacy, not the router or the tablet.** `ping` to *every* device on the local network failed with `sendto: No route to host`, but the router (192.168.4.1) was reachable. Claude Code's shell ran inside VS Code, and VS Code had no Local Network permission. mDNS discovery still worked because `mDNSResponder` is a system service.
- Ruled out on the eero: the tablet and laptop are on the same main network (not guest), on the same mesh unit, the IP matches, and the tablet is online and not paused or blocked. A second "Android" device on the eero is a **Skylight** frame, not the tablet. eero's "Private devices behave a little differently" note only refers to the Mac's private Wi-Fi address, which doesn't matter here.

## Next steps on the Mac Studio

1. **Give Local Network permission** to whichever app runs Claude Code and adb (VS Code, Terminal, iTerm, …): **System Settings → Privacy & Security → Local Network**, turn it on, then **quit and reopen that app**.
2. Put the Mac Studio on the **same main network as the tablet** (not the guest network). Either Wi-Fi or Ethernet to the eero works.
3. Confirm that the Mac can reach the network before pairing. Both of these should succeed:
   ```sh
   which adb || brew install --cask android-platform-tools
   ping -c 2 192.168.4.1                       # router
   ping -c 2 <tablet IP>                       # "No route to host" here = permission still missing
   ```
   (Some devices ignore ping. The real test is `nc -vz -G 3 <tablet IP> <pairing port>`, which should succeed.)
4. On the tablet: **Developer options → Wireless debugging** (turn it back on if needed; it may switch off after a reboot or Wi-Fi change) → **Pair device with pairing code**. Keep the dialog open. The user sends the 6-digit code. Codes expire quickly.
5. Find the pairing and connect ports automatically instead of waiting for the user to type them:
   ```sh
   adb mdns services
   # if that lists nothing, use macOS's own browser:
   dns-sd -B _adb-tls-pairing._tcp local.     # Ctrl-C after a second; note the instance name
   dns-sd -L <instance> _adb-tls-pairing._tcp local.   # shows host:port
   dns-sd -B _adb-tls-connect._tcp local.     # connect service (port differs from pairing)
   ```
6. Pair, then connect. The user sending the code counts as the OK to pair; pairing only adds the Mac as a trusted host.
   ```sh
   adb pair <IP>:<pairing-port> <code>
   adb connect <IP>:<connect-port>    # port shown on the main Wireless debugging screen
   adb devices -l
   ```
7. Read-only checks:
   ```sh
   adb shell getprop ro.build.version.release   # Android version
   adb shell getprop ro.build.version.sdk       # API level
   adb shell getprop ro.product.cpu.abi         # e.g. armeabi-v7a vs arm64-v8a
   adb shell getprop ro.product.cpu.abilist
   adb shell getprop ro.product.model
   ```
8. Choose the browser **after** reading the API level and ABI. Check each candidate APK's `minSdkVersion` and native ABI against the tablet before proposing it (for example with `aapt2 dump badging`, or the vendor's stated requirements).
9. Download APKs only from official release pages into a fresh, empty directory, and record their SHA-256 (`shasum -a 256`).
   - Grupetto: the project's official GitHub Releases page (believed to be `github.com/selalipop/grupetto`; confirm before downloading).
   - Browser: the vendor's own download or release page, not an APK mirror site.
10. For each install, show the exact command and wait for an OK:
    ```sh
    adb install /path/to/app.apk
    ```
    Don't use `-r`/`-d` downgrade flags or `pm uninstall`/`pm disable` on any Peloton package.

## After the installs (optional)

- The user generally wants devices on the network isolated from each other. On eero, isolation means the **guest network**; there's no isolation switch for the main network. The Peloton could move to the guest network once installs are done. Wireless debugging won't work from the main network after that.
- Turn Wireless debugging off when finished.

## Picking this up with Claude Code

Open the peloton_spotify_ridecues repo and say: "Read android/HANDOFF.md and continue." The tablet needs Wireless debugging turned on and re-paired or reconnected (the port changes after reboots).
