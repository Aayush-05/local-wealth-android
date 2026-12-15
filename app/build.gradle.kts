plugins {
    alias(libs.plugins.lw.android.application)
    alias(libs.plugins.lw.android.compose)
    alias(libs.plugins.lw.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.localwealth"

    defaultConfig {
        applicationId = "app.localwealth"
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // No real phones ship 32-bit x86; Play splits the rest per device.
        if (!project.hasProperty("lw.sideload")) ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    buildFeatures { buildConfig = true }

    // Gemma model pack, fetched by Play only when the user asks for on-device AI.
    // On-device models, each its own Play AI pack (fast-follow). The assistant pack differs by phone RAM.
    assetPacks += listOf(":ai_extractor", ":ai_embedder", ":ai_assistant")
    bundle {
        deviceTargetingConfig.set(file("device_targeting_config.xml"))
        deviceGroup {
            enableSplit = true
            defaultGroup = "other"
        }
    }
    packaging {
        // The RAG SDK ships several native libraries; LW only uses its Gemma embedding model.
        jniLibs.excludes += listOf("**/libgecko_embedding_model_jni.so", "**/libsqlite_vector_store_jni.so", "**/libtext_chunker_jni.so")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Release code (R8, shrinking) signed with the debug key, plus the debug test hooks: for checking release builds on a device.
        create("qa") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".qa"
            isDebuggable = true
            matchingFallbacks += "release"
        }
    }

    // `-Plw.sideload`: release code signed with the local debug key, split per CPU, for installing directly on a phone.
    // Play builds use Play App Signing instead; a sideloaded copy must be uninstalled before installing from Play.
    if (project.hasProperty("lw.sideload")) {
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("debug")
        splits {
            abi {
                isEnable = true
                reset()
                include("arm64-v8a", "armeabi-v7a")
                isUniversalApk = false
            }
        }
    }

    sourceSets {
        getByName("qa") {
            kotlin.srcDir("src/debug/kotlin")
            manifest.srcFile("src/debug/AndroidManifest.xml")
        }
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.database)
    implementation(projects.core.data)
    implementation(projects.core.security)
    implementation(projects.core.ui)
    implementation(projects.ingest)
    implementation(projects.ai)
    implementation(projects.importer)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
}
