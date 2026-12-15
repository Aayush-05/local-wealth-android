plugins {
    alias(libs.plugins.lw.android.library)
    alias(libs.plugins.lw.hilt)
}

android {
    namespace = "app.localwealth.importer"
}

dependencies {
    api(projects.core.data)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.pdfbox.android)
    // Bundled model: works offline, no Play services download.
    implementation(libs.mlkit.text.recognition)
}
