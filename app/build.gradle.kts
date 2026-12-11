import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// XContest API key + shared secret: put them in local.properties (never committed or shared):
//   XCONTEST_KEY=...
//   XCONTEST_SECRET=...
//   IGC_SIGN_KEY=...      (SkyNav's IGC signing key; without it IGC files are written unsigned)
//   LT24_APP_KEY=...      LiveTrack24 LiveTracking API v2 key + secret issued to SkyNav
//   LT24_APP_SECRET=...   (kept out of the public source, as LiveTrack24 asks)
// Without the XContest pair the app falls back to "save the IGC and open XContest in the browser".
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun localProp(k: String): String = (localProps.getProperty(k) ?: System.getenv(k) ?: "").trim().replace("\"", "")

android {
    namespace = "com.skynav"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.skynav4all.skynav"
        minSdk = 26
        targetSdk = 36
        versionCode = 100
        versionName = "0.9.98"
        // Only ship the CPU architectures real phones use: keeps the APK small.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        buildConfigField("String", "XCONTEST_KEY", "\"${localProp("XCONTEST_KEY")}\"")
        buildConfigField("String", "XCONTEST_SECRET", "\"${localProp("XCONTEST_SECRET")}\"")
        // IGC signing key (G record), base64 PKCS#8 – also only in local.properties
        buildConfigField("String", "IGC_SIGN_KEY", "\"${localProp("IGC_SIGN_KEY")}\"")
        buildConfigField("String", "LT24_APP_KEY", "\"${localProp("LT24_APP_KEY")}\"")
        buildConfigField("String", "LT24_APP_SECRET", "\"${localProp("LT24_APP_SECRET")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // put the map engine's native debug symbols in the bundle (readable crash reports in Play Console)
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    // core/ flight logic, now in the shared Kotlin Multiplatform module (also compiled for iOS)
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.maplibre)
    // the HTTP client MapLibre uses (same version), to make its map downloads gentle on MapTiler (data/GentleHttp.kt)
    implementation(libs.okhttp)
    // QR task scanning/showing: small, pure-Java ZXing (no Google Play Services needed)
    implementation(libs.zxing.embedded)
    // "Check for updates" in Settings → About: Google Play's in-app update (talks to the Play Store app)
    implementation(libs.play.app.update)

    testImplementation(libs.junit)
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
