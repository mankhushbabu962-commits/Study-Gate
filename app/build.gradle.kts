plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val resolvedVersionCode = (project.findProperty("appVersionCode") as? String)?.toIntOrNull() ?: 2000

android {
    namespace = "com.padhai.focusgate"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.padhai.focusgate"
        minSdk = 24
        targetSdk = 34
        versionCode = resolvedVersionCode
        versionName = "17.0.$resolvedVersionCode"
    }

    signingConfigs {
        create("focusgateFixed") {
            storeFile = file("focusgate-signing.jks")
            storePassword = "FocusGate2026!"
            keyAlias = "focusgate"
            keyPassword = "FocusGate2026!"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("focusgateFixed")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("focusgateFixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    testImplementation("junit:junit:4.13.2")
}
