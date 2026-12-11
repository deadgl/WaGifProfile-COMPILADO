plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "app.trick0xc.wagifprofile"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.trick0xc.wagifprofile"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            // Hooks are found by name at run time: keep the code readable and unshrunk
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
}
