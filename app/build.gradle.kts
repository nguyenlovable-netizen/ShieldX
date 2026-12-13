import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ver = Properties().apply { file("../version.properties").inputStream().use { load(it) } }
val ghRepo = (findProperty("GITHUB_REPO") as String?) ?: "OWNER/REPO"
val ksFile = file(System.getenv("KS_FILE") ?: "../keystore/app.p12")

android {
    namespace = "com.shieldx.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.shieldx.app"
        minSdk = 24
        targetSdk = 34
        versionCode = ver.getProperty("VERSION_CODE").trim().toInt()
        versionName = ver.getProperty("VERSION_NAME").trim()
        buildConfigField("String", "GITHUB_REPO", "\"$ghRepo\"")
    }

    signingConfigs {
        create("release") {
            storeFile = ksFile
            storeType = "PKCS12"
            storePassword = System.getenv("KS_PASS") ?: ""
            keyAlias = "shieldx"
            keyPassword = System.getenv("KS_PASS") ?: ""
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (ksFile.exists()) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
