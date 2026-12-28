plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "org.glimpse.feature.searchupload"
    compileSdk = 36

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
