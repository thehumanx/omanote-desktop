plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
}

// The desktop versions of a few small Android APIs the shared UI calls (see
// src/main/kotlin/android/README.md). Only the desktop build depends on this module; on Android
// the real classes are used.
kotlin { jvmToolchain(17) }

dependencies {
    implementation(compose.runtime)
    // Android bundles org.json; the desktop gets the same library.
    api("org.json:json:20240303")
}
