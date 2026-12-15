plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.ai.pack) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}

// bundletool, for testing Play delivery of the AI packs locally:
//   ./gradlew bundletool -Pbt="build-apks --local-testing --bundle=... --output=..."
val bundletool: Configuration by configurations.creating
dependencies {
    bundletool("com.android.tools.build:bundletool:1.18.1")
    bundletool(kotlin("stdlib", "2.2.21")) // install-apks talks to adb through ddmlib, which needs it
}
tasks.register<JavaExec>("bundletool") {
    classpath = bundletool
    mainClass.set("com.android.tools.build.bundletool.BundleToolMain")
    args((providers.gradleProperty("bt").orNull ?: "help").split(" ").filter { it.isNotBlank() })
}
