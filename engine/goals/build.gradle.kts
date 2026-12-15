plugins {
    alias(libs.plugins.lw.jvm.library)
}

dependencies {
    api(projects.core.model)
    api(projects.engine.insights)
}
