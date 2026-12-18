plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.lynx.alghaileeadmin"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.lynx.alghaileeadmin"
        minSdk = 24
        targetSdk = 34
        versionCode = 79
        versionName = "7.4.0-WhapiCloud"
    }
    signingConfigs {
        create("release") {
            storeFile = file("alghaileeadmin.keystore")
            storePassword = "alghailee_admin_keystore_2026"
            keyAlias = "ag_admin_key"
            keyPassword = "alghailee_admin_keystore_2026"
            enableV1Signing = true
            enableV2Signing = true
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("release") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }
    buildFeatures { viewBinding = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
