pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "LocalWealth"

include(":app")
include(":core:model")
include(":core:database")
include(":core:security")
include(":core:ui")
include(":core:data")
include(":parser")
include(":ingest")
include(":engine:ledger")
include(":engine:categorize")
include(":engine:insights")
include(":engine:goals")
include(":engine:tax")
include(":engine:assistant")
include(":ai")
include(":importer")
include(":ai_extractor")
include(":ai_embedder")
include(":ai_assistant")
