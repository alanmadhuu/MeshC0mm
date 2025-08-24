plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.example.bleprojectnew"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.bleprojectnew"
        minSdk = 27
        targetSdk = 36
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

    // Java 21 (will build; AGP may warn it's not officially supported)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }
    // ✅ New Kotlin DSL (replaces kotlinOptions { jvmTarget = "..." })
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }

    buildFeatures { dataBinding = true
                    viewBinding = true}

    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    // UI/test
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // BLE Mesh stack
    implementation(libs.nordic.mesh)
    implementation(libs.nordic.ble)
    implementation(libs.nordic.ble.ktx)

    // GPS
    implementation(libs.play.services.location)

    // Background work
    implementation(libs.work.runtime.ktx)

    // Networking
    implementation(libs.okhttp)

    // Desugaring (via catalog, updated to 2.1.5)
    coreLibraryDesugaring(libs.desugar.jdk)
}
