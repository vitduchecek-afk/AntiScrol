plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// CI passes -PshortsVersionName=0.1.0. The version code is derived from it so that a newer
// version always installs over an older one.
val shortsVersionName = (findProperty("shortsVersionName") as String?)?.takeIf { it.isNotBlank() } ?: "0.1.0"
val shortsVersionCode = shortsVersionName.split(".").map { it.toIntOrNull() ?: 0 }.let { parts ->
    val (major, minor, patch) = List(3) { parts.getOrElse(it) { 0 } }
    major * 10000 + minor * 100 + patch
}.coerceAtLeast(1)

android {
    namespace = "cz.antiscrol.shorts"
    compileSdk = 35

    defaultConfig {
        applicationId = "cz.antiscrol.shorts"
        minSdk = 26
        targetSdk = 35
        versionCode = shortsVersionCode
        versionName = shortsVersionName
    }

    signingConfigs {
        // The same committed test key as AntiScrol, see app/build.gradle.kts. Not a secret.
        create("shared") {
            storeFile = rootProject.file("keystore/antiscrol-test.jks")
            storePassword = "antiscrol"
            keyAlias = "antiscrol"
            keyPassword = "antiscrol"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("shared")
        }
        debug {
            signingConfig = signingConfigs.getByName("shared")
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

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(project(":youtube-core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
}
