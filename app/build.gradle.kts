plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.zyon.flow"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.zyon.flow"
        minSdk = 26
        targetSdk = 36
        // Monotonic above prior 23/24 dev APKs so Android installs cleanly as an upgrade.
        versionCode = 25
        versionName = "1.9"
        vectorDrawables { useSupportLibrary = true }
    }

    val releaseKeystoreFile = file(System.getenv("FLOW_KEYSTORE_PATH") ?: "keystore/release.keystore")
    val releaseStorePassword = System.getenv("FLOW_STORE_PASSWORD")
    val releaseKeyAlias = System.getenv("FLOW_KEY_ALIAS")
    val releaseKeyPassword = System.getenv("FLOW_KEY_PASSWORD")
    val hasReleaseSigning =
        releaseKeystoreFile.exists() &&
            !releaseStorePassword.isNullOrBlank() &&
            !releaseKeyAlias.isNullOrBlank() &&
            !releaseKeyPassword.isNullOrBlank()

    signingConfigs {
        create("release") {
            storeFile = releaseKeystoreFile
            storePassword = releaseStorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
    }

    // Omit Google's encrypted dependency metadata block for F-Droid / IzzyOnDroid.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


    buildFeatures {
        compose = true
    }

    androidResources {
        // LUT cubes are already dense binary; storing them keeps build fast and
        // lets the loader skip/read without inflating 7.6 MB on every access.
        noCompress += "bin"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")

    implementation("androidx.compose.ui:ui:1.12.1")
    implementation("androidx.compose.ui:ui-graphics:1.12.1")
    implementation("androidx.compose.foundation:foundation:1.12.1")
    implementation("androidx.compose.material3:material3:1.5.0-alpha28")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
