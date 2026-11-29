import java.util.Properties

plugins {
    id("com.android.application")
}

val signingProperties = Properties().apply {
    val localSigningFile = rootProject.file("signing.local.properties")
    if (localSigningFile.isFile) {
        localSigningFile.inputStream().use(::load)
    }
}

val signingStoreFile = providers.gradleProperty("hypermodifierStoreFile").orNull
    ?: signingProperties.getProperty("storeFile")
val signingKeyAlias = providers.gradleProperty("hypermodifierKeyAlias").orNull
    ?: signingProperties.getProperty("keyAlias")
val signingPassword = providers.gradleProperty("hypermodifierSigningPassword")
    .orElse(providers.environmentVariable("HYPERMODIFIER_SIGNING_PASSWORD"))
    .orNull ?: signingProperties.getProperty("signingPassword")
val hasReleaseSigning = !signingStoreFile.isNullOrBlank()
    && !signingKeyAlias.isNullOrBlank()
    && !signingPassword.isNullOrBlank()

android {
    namespace = "com.aritxonly.myhypermodifier"
    compileSdk = 37
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.aritxonly.hyperwidgetkit"
        minSdk = 33
        targetSdk = 35
        versionCode = 20000
        versionName = "2.0.0"
        ndk { abiFilters += "arm64-v8a" }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(signingStoreFile)
                storePassword = signingPassword
                keyAlias = signingKeyAlias
                keyPassword = signingPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
}
