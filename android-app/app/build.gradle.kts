plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val jarvisApiBaseUrl = providers.gradleProperty("JARVIS_API_BASE_URL")
    .orElse("https://jarvis-api-xg0a.onrender.com")
    .get()

android {
    namespace = "com.akshat.jarvis"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.akshat.jarvis"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.3.2"
        buildConfigField("String", "JARVIS_API_BASE_URL", "\"$jarvisApiBaseUrl\"")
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
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
