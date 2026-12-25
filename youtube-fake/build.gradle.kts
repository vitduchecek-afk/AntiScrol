// A test stand-in for the YouTube app, for emulators only: the same package name, view ids and
// screen reader labels, made-up content. It is never released and never installed on a phone.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "cz.antiscrol.fakeyoutube"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.google.android.youtube"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "test"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(libs.androidx.recyclerview)
}
