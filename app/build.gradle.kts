import com.android.build.api.variant.FilterConfiguration.FilterType.ABI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.glimpse.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.verbaljungle.glimpse"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.1"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    flavorDimensions += "network"
    productFlavors {
        create("offline") {
            dimension = "network"
            isDefault = true
            buildConfigField("boolean", "HAS_UPLOAD_MODULE", "false")
        }
        create("standard") {
            dimension = "network"
            buildConfigField("boolean", "HAS_UPLOAD_MODULE", "true")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Omit encrypted Google Play dependency metadata block (required for F-Droid reproducible builds).
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:assist"))
    implementation(project(":feature:ocr"))
    implementation(project(":feature:barcode"))
    implementation(project(":feature:translate"))
    implementation(project(":feature:search"))
    implementation(project(":feature:overlay"))

    "standardImplementation"(project(":feature:search-upload"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}

val abiCodes = mapOf(
    "arm64-v8a" to 1,
    "x86_64" to 2,
)

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val abiName = output.filters.find { it.filterType == ABI }?.identifier
            val abiCode = abiCodes[abiName]
            if (abiCode != null) {
                val baseVersionCode = output.versionCode.get() ?: 1
                output.versionCode.set(baseVersionCode * 10 + abiCode)
            }
        }
    }
}
