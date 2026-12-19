plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "cn.enaium.webp.example.animation.jvm"
    compileSdk = 36
    defaultConfig {
        applicationId = "cn.enaium.webp.example.animation"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":libwebp-kmp"))
    implementation(project(":examples:webp_animation"))
}
