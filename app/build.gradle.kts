plugins {
    id("com.android.application")
}
val signingStoreFile = providers.environmentVariable("TERMINAL_SIGNING_KEYSTORE").orNull
val signingStorePassword = providers.environmentVariable("TERMINAL_SIGNING_STORE_PASSWORD").orNull
val signingKeyAlias = providers.environmentVariable("TERMINAL_SIGNING_KEY_ALIAS").orNull
val signingKeyPassword = providers.environmentVariable("TERMINAL_SIGNING_KEY_PASSWORD").orNull
val hasReleaseSigning = listOf(signingStoreFile, signingStorePassword, signingKeyAlias, signingKeyPassword)
    .all { !it.isNullOrBlank() }

android {
    namespace = "com.waizusora.terminal"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.waizusora.terminal"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake { cppFlags += "-std=c++20" }
        }
    }

    splits {\n        abi {\n            isEnable = true\n            reset()\n            include("arm64-v8a", "x86_64")\n            isUniversalApk = false\n        }\n    }\n\n    signingConfigs {
        if (hasReleaseSigning) {
            create("ciRelease") {
                storeFile = file(requireNotNull(signingStoreFile))
                storePassword = requireNotNull(signingStorePassword)
                keyAlias = requireNotNull(signingKeyAlias)
                keyPassword = requireNotNull(signingKeyPassword)
                storeType = "JKS"
            }
        }
    }

    buildTypes {
        debug { isDebuggable = true }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("ciRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
