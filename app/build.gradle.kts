import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val sherpaVersion = "v2.0.4"
val sherpaArchiveName = "sherpa-onnx-$sherpaVersion-android.tar.bz2"
val sherpaDownloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/$sherpaVersion/$sherpaArchiveName"
val sherpaJniDir = layout.buildDirectory.dir("generated/sherpaJniLibs")

val downloadSherpaOnnxLibs by tasks.registering {
    val outDir = sherpaJniDir.get().asFile
    val marker = File(outDir, "arm64-v8a/libsherpa-onnx-jni.so")
    outputs.dir(outDir)

    doLast {
        if (marker.exists()) {
            logger.lifecycle("sherpa-onnx $sherpaVersion native libs already present.")
            return@doLast
        }
        val cacheDir = File(rootProject.projectDir, ".gradle/sherpa-cache")
        cacheDir.mkdirs()
        val archiveFile = File(cacheDir, sherpaArchiveName)
        if (!archiveFile.exists()) {
            logger.lifecycle("Downloading $sherpaDownloadUrl ...")
            URI(sherpaDownloadUrl).toURL().openStream().use { input ->
                archiveFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        outDir.mkdirs()
        logger.lifecycle("Extracting arm64-v8a native libraries from $sherpaArchiveName ...")
        // Extract only arm64-v8a .so files to keep the APK lean and fast
        val proc = ProcessBuilder(
            "tar", "-xjf", archiveFile.absolutePath,
            "-C", outDir.absolutePath,
            "--strip-components=2",
            "./jniLibs/arm64-v8a/libonnxruntime.so",
            "./jniLibs/arm64-v8a/libsherpa-onnx-jni.so"
        ).redirectErrorStream(true).start()
        val output = proc.inputStream.bufferedReader().readText()
        if (proc.waitFor() != 0) {
            throw GradleException("Failed to extract sherpa-onnx libs: $output")
        }
        val abiDir = File(outDir, "arm64-v8a")
        abiDir.mkdirs()
        File(outDir, "libonnxruntime.so").takeIf { it.exists() }?.renameTo(File(abiDir, "libonnxruntime.so"))
        File(outDir, "libsherpa-onnx-jni.so").takeIf { it.exists() }?.renameTo(File(abiDir, "libsherpa-onnx-jni.so"))
    }
}

android {
    namespace = "com.diripirate.localwispr"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.diripirate.localwispr"
        minSdk = 29
        targetSdk = 35
        val ciRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
        versionCode = 10 + ciRunNumber
        versionName = "1.2.$ciRunNumber"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDir(sherpaJniDir)
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("RELEASE_STORE_FILE")
            if (!keystorePath.isNullOrBlank() && File(keystorePath).exists()) {
                storeFile = File(keystorePath)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val releaseSigning = signingConfigs.getByName("release")
            signingConfig = if (releaseSigning.storeFile != null) {
                releaseSigning
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
}

tasks.named("preBuild") {
    dependsOn(downloadSherpaOnnxLibs)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
