// Test stand-ins for Facebook, X and LinkedIn, for emulators only: the package names and the descriptions of
// tabs, no view ids, made-up content. They are never released.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "cz.antiscrol.fakesocial"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "test"
    }

    flavorDimensions += "app"
    productFlavors {
        create("facebook") { applicationId = "com.facebook.katana" }
        create("linkedin") { applicationId = "com.linkedin.android" }
        // Not to be guarded but closed: TikTok and a browser that AntiScrol does not know.
        create("tiktok") { applicationId = "com.zhiliaoapp.musically" }
        create("browser") { applicationId = "org.example.browser" }
        create("x") { applicationId = "com.twitter.android" }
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
