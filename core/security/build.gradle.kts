plugins {
    alias(libs.plugins.lw.android.library)
    alias(libs.plugins.lw.hilt)
}

android {
    namespace = "app.localwealth.core.security"
}

dependencies {
    api(libs.androidx.biometric)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.turbine)
}
