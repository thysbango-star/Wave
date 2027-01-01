import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Config comes from environment variables (CI secrets) or wave.properties (local).
val waveProps = Properties().apply {
    val f = rootProject.file("wave.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun cfg(key: String, default: String = ""): String =
    System.getenv(key)?.takeIf { it.isNotBlank() } ?: waveProps.getProperty(key)?.takeIf { it.isNotBlank() } ?: default
fun quoted(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val keystorePath = cfg("WAVE_KEYSTORE_PATH")

android {
    namespace = "app.wave.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.wave.android"
        minSdk = 26
        targetSdk = 35
        versionCode = cfg("WAVE_VERSION_CODE", "1").toInt()
        versionName = cfg("WAVE_VERSION_NAME", "1.0.0")

        buildConfigField("String", "BASE44_APP_ID", quoted(cfg("BASE44_APP_ID")))
        buildConfigField("String", "BASE44_API_URL", quoted(cfg("BASE44_API_URL", "https://base44.app").trimEnd('/')))
        buildConfigField("String", "WAVE_SITE_URL", quoted(cfg("WAVE_SITE_URL").trimEnd('/')))
        buildConfigField("String", "WAVE_FUNCTIONS_URL", quoted(cfg("WAVE_FUNCTIONS_URL").trimEnd('/')))
        // Spotify (Authorization Code + PKCE — no client secret in the app)
        // Public Client ID of the "Wave" Spotify app (PKCE — not a secret). Override with the SPOTIFY_CLIENT_ID secret.
        buildConfigField("String", "SPOTIFY_CLIENT_ID", quoted(cfg("SPOTIFY_CLIENT_ID", "31c613f522094569ad36517169173603")))
        buildConfigField("String", "SPOTIFY_REDIRECT_URI", quoted(cfg("SPOTIFY_REDIRECT_URI", "http://127.0.0.1:43823/callback")))
    }

    signingConfigs {
        if (keystorePath.isNotBlank() && file(keystorePath).exists()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = cfg("WAVE_KEYSTORE_PASSWORD")
                keyAlias = cfg("WAVE_KEY_ALIAS")
                keyPassword = cfg("WAVE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Falls back to the debug key so CI always produces an installable APK.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.2")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    // The home-screen widget
    implementation("androidx.glance:glance-appwidget:1.1.1")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.8.1")
}
