plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    kotlin("kapt") // 👈 添加
}

android {
    namespace = "com.lcurase.chips"
    compileSdk = 34

    buildFeatures {
        compose = true // 启用 Compose
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.10" // 请根据 AS 版本调整
    }

    defaultConfig {
        applicationId = "com.lcurase.chips"
        minSdk = 29
        targetSdk = 31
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
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material.ExperimentalMaterialApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi"
        )
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    implementation(libs.nanohttpd)
    implementation(libs.zxing.core)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    kapt(libs.androidx.room.room.compiler)

    implementation(libs.androidx.ui)
    implementation(libs.androidx.compose.material.material)
    implementation(libs.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation.foundation)

    implementation(libs.androidx.lifecycle.lifecycle.runtime.compose2)
    implementation(libs.androidx.compose.ui.ui.viewbinding5)
    implementation(libs.androidx.activity.activity.compose)

    implementation(libs.google.gson)
}