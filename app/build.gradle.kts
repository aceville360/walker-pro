plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystorePath = System.getenv("WALKER_KEYSTORE") ?: ""

android {
    namespace = "com.walkerpro.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.walkerpro.app"
        minSdk = 32
        targetSdk = 36
        versionCode = 7
        versionName = "1.2.2"

        // M2: default to the local mock engine so no account/backend is needed.
        buildConfigField("boolean", "USE_MOCK", "false")
        buildConfigField("String", "PLAY_INTEGRITY_CLOUD_PROJECT", "\"750299571593\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"\"")
        buildConfigField("String", "API_BASE_URL", "\"https://10.0.2.2:8787/\"")
    }

    signingConfigs {
        if (keystorePath.isNotEmpty()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("WALKER_STORE_PASS")
                keyAlias = System.getenv("WALKER_KEY_ALIAS")
                keyPassword = System.getenv("WALKER_KEY_PASS")
            }
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.health.connect:connect-client:1.1.0-rc02")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // M2 sync client (mirrors upstream Retrofit + Gson stack)
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("com.google.android.play:integrity:1.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("androidx.glance:glance-appwidget:1.1.0")
    implementation("com.android.billingclient:billing-ktx:7.0.0")
}
