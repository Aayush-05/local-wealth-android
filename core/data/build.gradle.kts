plugins {
    alias(libs.plugins.lw.android.library)
    alias(libs.plugins.lw.hilt)
}

android {
    namespace = "app.localwealth.core.data"
}

dependencies {
    api(projects.core.database)
    implementation(projects.core.security)
    api(projects.parser)
    api(projects.engine.ledger)
    api(projects.engine.categorize)
    api(projects.engine.insights)
    api(projects.engine.goals)
    implementation(libs.androidx.room.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
