plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.fittrack.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fittrack.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        buildConfig = true
    }
}

// Export the Room schema per version so migrations can be written against
// the exact SQL Room expects, and checked in review.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Compose BOM
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Core
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Navigation
    implementation("androidx.navigation:navigation-compose:2.8.5")

    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // JSON for TypeConverters
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Image loading
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")

    // Google Play Billing
    implementation("com.android.billingclient:billing-ktx:7.1.1")

    // Konfetti for the PR celebration animation.
    implementation("nl.dionsegijn:konfetti-compose:2.0.5")

    // Health Connect — write workouts to the system Health store.
    // Pinned to alpha10 because the 1.1.0-rc series requires compileSdk 36 +
    // AGP 8.9.1, and this project is on compileSdk 35 / AGP 8.7.3. The API
    // surface used by HealthConnectService is stable across this range.
    // When you next upgrade AGP, bump to the latest 1.1.x release.
    implementation("androidx.health.connect:connect-client:1.1.0-alpha10")

    // Home-screen widget (Jetpack Glance).
    implementation("androidx.glance:glance-appwidget:1.1.1")

    // Wear OS companion link (on-device Data Layer; no server).
    implementation("com.google.android.gms:play-services-wearable:19.0.0")

    // JVM unit tests for the UI-free logic (CSV import parsing, watch protocol).
    testImplementation("junit:junit:4.13.2")
}
