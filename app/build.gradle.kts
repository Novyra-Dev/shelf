plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "dev.shelf.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.shelf.app"
        minSdk = 26; targetSdk = 35
        versionCode = 12; versionName = "0.10.0"
    }
    // Optional fixed signing key (same env names Stash uses), so new builds update over old ones.
    val keyFile = System.getenv("KEYSTORE_FILE")
    val haveKey = keyFile != null && file(keyFile).exists()
    signingConfigs {
        if (haveKey) create("fixed") {
            storeFile = file(keyFile!!)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
    buildTypes {
        debug { if (haveKey) signingConfig = signingConfigs.getByName("fixed") }
        // The release build is much faster than the debug build (R8 and no debug overhead).
        // Without a fixed key it is signed with the debug key, so it still installs.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (haveKey) signingConfigs.getByName("fixed") else signingConfigs.getByName("debug")
        }
    }
    lint { checkReleaseBuilds = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Pure Java RAR reader for CBR files (RAR 4 only, no RAR 5).
    implementation("com.github.junrar:junrar:7.5.5")
    // 7-Zip reader for CB7 files (LZMA2 needs the xz library).
    implementation("org.apache.commons:commons-compress:1.26.2")
    implementation("org.tukaani:xz:1.9")
    testImplementation("junit:junit:4.13.2")
}
