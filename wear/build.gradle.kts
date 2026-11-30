plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Wear OS companion: a remote for the phone's active workout (current
// exercise, "Done" for the next set, rest countdown). It never stores
// workouts; the phone is the source of truth.
android {
    namespace = "com.fittrack.app.wear"
    compileSdk = 35

    defaultConfig {
        // Must equal the phone app's id (and be signed with the same key) for
        // the Wearable Data Layer to pair the two.
        applicationId = "com.fittrack.app"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    // The wire format lives once, in the phone module, and is compiled into
    // both apps so the two sides cannot drift apart.
    sourceSets["main"].java.srcDir("../app/src/main/java/com/fittrack/app/watch/protocol")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")

    // Compose for Wear OS
    implementation("androidx.wear.compose:compose-material:1.4.0")
    implementation("androidx.wear.compose:compose-foundation:1.4.0")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Wearable Data Layer: local sync with the paired phone, no server.
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
}
