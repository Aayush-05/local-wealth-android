plugins {
    alias(libs.plugins.lw.android.library)
    alias(libs.plugins.lw.android.compose)
}

android {
    namespace = "app.localwealth.core.ui"
}

dependencies {
    api(projects.core.model)
    api(libs.androidx.compose.material.icons)
}
