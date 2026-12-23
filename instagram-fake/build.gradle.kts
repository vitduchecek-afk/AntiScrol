// A test stand-in for the Instagram app, for emulators only: the same package name, view ids and
// ways of moving around, made-up content. It is never released and never installed on a phone.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "cz.antiscrol.fakeinstagram"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.instagram.android"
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
