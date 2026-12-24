plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "org.glimpse.feature.searchupload"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 33
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(project(":feature:search"))
    implementation(libs.kotlinx.coroutines.core)
}
