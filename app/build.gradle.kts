plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.doomless.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.doomless.launcher"
        minSdk = 31
        targetSdk = 35
        // Rises with every automatic build, so a new one installs over the old one.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt() + (System.getenv("DOOMLESS_BUMP") ?: "0").toInt()
        versionName = "4.0.$versionCode"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // One fixed TEST key, so updates keep installing. Make a private one before selling phones.
    signingConfigs {
        getByName("debug") {
            storeFile = file("test.keystore")
            storePassword = "android"
            keyAlias = "doomless-test"
            keyPassword = "android"
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")

    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
