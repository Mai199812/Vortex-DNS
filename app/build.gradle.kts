import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore/keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.vortexdns.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vortexdns.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        ndk {
            // Optimizado para Moto G34 5G (Snapdragon 695 5G · ARM64)
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
    create("release") {
        val keystoreFile = file(System.getenv("VORTEX_KEYSTORE_PATH") ?: "../keystore/vortexdns-release.jks")
        if (keystoreFile.exists()) {
            storeFile = keystoreFile
            storePassword = System.getenv("VORTEX_STORE_PASSWORD") ?: keystoreProps.getProperty("storePassword")
            keyAlias = "vortexdns_release"
            keyPassword = System.getenv("VORTEX_KEY_PASSWORD") ?: keystoreProps.getProperty("keyPassword")
        }
    }
}

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile?.exists() == true }
                ?: signingConfigs.getByName("debug")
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
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Integración oficial Shizuku / ShizukuNext
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
