import javax.inject.Inject

plugins {
    id("com.android.application")
}

android {
    namespace = "com.roundangle.ridecues"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.roundangle.ridecues"
        minSdk = 30      // the Peloton tablet runs Android 11 (API 30)
        targetSdk = 36
        versionCode = 8
        versionName = "0.5"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.18.0")
}

/**
 * The page lives at the repo root (index.html + presets/), where GitHub Pages serves it to phones.
 * This copies it into the APK's assets as web/, so the tablet always gets the same page; nothing to sync by hand.
 */
abstract class BundleWebPage : DefaultTask() {
    @get:InputFile abstract val page: RegularFileProperty
    @get:InputDirectory abstract val presets: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val fs: FileSystemOperations

    @TaskAction
    fun bundle() {
        fs.sync {
            into(outputDir)
            into("web") {
                from(page)
                into("presets") { from(presets) }
            }
        }
    }
}

val bundleWebPage = tasks.register<BundleWebPage>("bundleWebPage") {
    val webRoot = rootDir.parentFile
    page.set(File(webRoot, "index.html"))
    presets.set(File(webRoot, "presets"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleWebPage, BundleWebPage::outputDir)
    }
}
