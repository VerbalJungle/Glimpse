import com.android.build.api.variant.FilterConfiguration.FilterType.ABI
import java.io.File
import java.util.Properties

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) {
        file.inputStream().use(::load)
    }
}

fun signingProp(propKey: String, envKey: String): String? =
    keystoreProperties.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

val releaseStorePath = signingProp("storeFile", "GLIMPSE_KEYSTORE_PATH")
val releaseStoreFile = releaseStorePath?.let { path ->
    val candidate = File(path)
    if (candidate.isAbsolute) candidate else rootProject.file(path)
}
val releaseStorePassword = signingProp("storePassword", "GLIMPSE_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingProp("keyAlias", "GLIMPSE_KEY_ALIAS")
val releaseKeyPassword = signingProp("keyPassword", "GLIMPSE_KEY_PASSWORD") ?: releaseStorePassword
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStoreFile.isFile &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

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
        versionCode = 2
        versionName = "1.1.0"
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

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
