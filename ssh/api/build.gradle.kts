plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":domain:connection"))
    implementation(project(":transport:api"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
