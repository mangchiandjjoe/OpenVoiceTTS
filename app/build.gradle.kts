import java.net.HttpURLConnection
import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.openvoice.tts"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.openvoice.tts"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    // Official Sherpa-ONNX Android AAR placed in app/libs/ (run ./gradlew downloadSherpaOnnxAar)
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.commons.compress)

    testImplementation(libs.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation(libs.androidx.ui.tooling)
}

/**
 * Convenience task to download the latest official Sherpa-ONNX Android AAR into app/libs/.
 * Usage: ./gradlew :app:downloadSherpaOnnxAar
 */
tasks.register("downloadSherpaOnnxAar") {
    group = "sherpa-onnx"
    description = "Downloads the latest prebuilt sherpa-onnx Android AAR from GitHub Releases into app/libs/"

    doLast {
        val libsDir = file("libs")
        libsDir.mkdirs()

        val existingAar = libsDir.listFiles()?.firstOrNull {
            it.name.startsWith("sherpa-onnx") && it.name.endsWith(".aar")
        }
        if (existingAar != null) {
            logger.lifecycle("Sherpa-ONNX AAR already exists: ${existingAar.absolutePath}")
            return@doLast
        }

        val apiUrl = "https://api.github.com/repos/k2-fsa/sherpa-onnx/releases?per_page=15"
        logger.lifecycle("Checking recent sherpa-onnx releases at $apiUrl ...")
        val conn = URI(apiUrl).toURL().openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "OpenVoiceTTS-Gradle")
        val json = conn.inputStream.bufferedReader().use { it.readText() }

        val regex = Regex("\"browser_download_url\"\\s*:\\s*\"(https://github\\.com/k2-fsa/sherpa-onnx/releases/download/[^\"/]+/sherpa-onnx-static-link-onnxruntime-[0-9]+\\.[0-9]+\\.[0-9]+\\.aar)\"")
        val aarUrl = regex.find(json)?.groupValues?.get(1)
            ?: error(
                "Could not locate a prebuilt .aar asset in the latest GitHub release. " +
                    "Please download sherpa-onnx-<version>.aar from https://github.com/k2-fsa/sherpa-onnx/releases " +
                    "or https://huggingface.co/csukuangfj2/sherpa-onnx-libs and copy it into app/libs/."
            )

        val fileName = aarUrl.substringAfterLast("/")
        val targetFile = File(libsDir, fileName)
        logger.lifecycle("Downloading $aarUrl -> ${targetFile.absolutePath}")
        URI(aarUrl).toURL().openStream().use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        logger.lifecycle("Downloaded ${targetFile.name} (${targetFile.length() / (1024 * 1024)} MB)")
    }
}
