plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The Fakarni watch app (Wear OS). It only rings urgent reminders as a real alarm on the
// watch; everything else comes from the phone. It must have the same app id and signing
// key as the phone app, so install both from the same build.
android {
    namespace = "com.fakarni.app.wear"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fakarni.app"
        minSdk = 30                          // Wear OS 3+
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.0"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.wear:wear-phone-interactions:1.0.1")   // hide the phone's copy
    implementation("com.google.android.gms:play-services-wearable:18.2.0")
}
