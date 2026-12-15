import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: GitHub Actions passes the key through environment variables (repo secrets);
// on this PC it comes from the private folder next to the project (never committed).
val signing = Properties().apply {
    val f = rootProject.file("../YaDone-signing/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(env: String, prop: String): String? = System.getenv(env) ?: signing.getProperty(prop)

// Version: GitHub Actions sets YADONE_VERSION_CODE to the build number, so every push is a newer version.
val buildNumber = (System.getenv("YADONE_VERSION_CODE") ?: "1").toInt()
// What people see: 1.1 is build 38, then 1.2, 1.3... (builds up to 37 were called 1.0.x)
val shownVersion = System.getenv("YADONE_VERSION_NAME") ?: "1.${maxOf(0, buildNumber - 37)}"

android {
    namespace = "com.yadone.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.yadone.app"
        minSdk = 31
        targetSdk = 36
        versionCode = buildNumber
        versionName = shownVersion
        // the on-device voice engine ships for 64-bit ARM phones only (keeps the app smaller)
        ndk { abiFilters += "arm64-v8a" }
    }
    // model files are read straight from the APK, so keep them uncompressed
    androidResources { noCompress += listOf("ogg") }

    signingConfigs {
        val store = secret("YADONE_KEYSTORE_FILE", "storeFile")
        if (store != null) create("yadone") {
            storeFile = file(store)
            storePassword = secret("YADONE_KEYSTORE_PASSWORD", "storePassword")
            keyAlias = secret("YADONE_KEY_ALIAS", "keyAlias")
            keyPassword = secret("YADONE_KEY_PASSWORD", "keyPassword")
        }
    }
    buildTypes {
        // both builds use the same key, so a build from this PC and an update from GitHub can replace each other
        val key = signingConfigs.findByName("yadone")
        release { isMinifyEnabled = false; if (key != null) signingConfig = key }
        debug { if (key != null) signingConfig = key }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // MapLibre (BSD-2): vector map drawn with our own style, tiles from OpenFreeMap (OpenStreetMap data)
    implementation("org.maplibre.gl:android-sdk:13.8.0")
    // fused location + geofences for "remind me when I get there"
    implementation("com.google.android.gms:play-services-location:21.4.0")
    testImplementation("junit:junit:4.13.2")
}
