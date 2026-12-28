import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// One key for every build, so any APK installs over any older one. It lives outside the repo
// (%USERPROFILE%\.orbit\signing.properties). Without it the build uses Android's debug key, which is fine
// for your own phone.
val signing = Properties().apply {
    val file = File(System.getProperty("user.home"), ".orbit/signing.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

// Minutes since 2026-01-01: always higher than the last build, as Android requires for updates.
val build = ((System.currentTimeMillis() - 1_767_225_600_000L) / 60_000L).toInt()

android {
    namespace = "com.orbit.app"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.orbit.app"
        minSdk = 26
        targetSdk = 36
        versionCode = build
        versionName = "0.1.$build"
    }
    signingConfigs {
        if (!signing.isEmpty) create("orbit") {
            storeFile = File(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.findByName("orbit") ?: signingConfigs.getByName("debug") }
        release {
            signingConfig = signingConfigs.findByName("orbit") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":character"))
    val compose = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(compose)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}
