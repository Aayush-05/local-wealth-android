plugins {
    alias(libs.plugins.lw.android.library)
    alias(libs.plugins.lw.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.localwealth.ai"
}

dependencies {
    api(projects.core.data)
    api(projects.engine.assistant)
    api(projects.engine.tax)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    // Gemini Nano through Android AICore, where the phone has it.
    implementation(libs.mlkit.genai.prompt)
    // Gemma on every other phone, from a model file delivered by Play or imported by the user.
    implementation(libs.mediapipe.tasks.genai)
    // EmbeddingGemma (smart categories) through Google's on-device RAG SDK.
    implementation(libs.localagents.rag)
    // Play for On-device AI: Google Play delivers the model packs.
    implementation(libs.play.ai.delivery)
}
