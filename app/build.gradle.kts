plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.nearbikes.tile"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.nearbikes.tile"
        minSdk = 30
        targetSdk = 34
        versionCode = 8
        versionName = "1.7"
    }
    // One fixed debug key, so each build installs over the last one and keeps your favorites.
    // It is a debug key on purpose: it only matters to watches with debugging turned on.
    signingConfigs {
        getByName("debug") {
            storeFile = file("nearbikes-debug.keystore")
            storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.wear.tiles:tiles:1.4.1")
    implementation("androidx.wear.protolayout:protolayout:1.2.1")
    implementation("androidx.wear.protolayout:protolayout-expression:1.2.1")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1")
    implementation("androidx.concurrent:concurrent-futures-ktx:1.2.0")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
