plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The app's screens, shared by the Android app and the desktop app (spec
// 2026-11-27-shared-ui-desktop-parity-design.md). Like :shared, both targets are JVMs, so the
// code lives in one JVM source set (jvmShared); androidMain and desktopMain hold the few
// platform pieces (expect/actual).
kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    jvm("desktop") {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }

    applyDefaultHierarchyTemplate()

    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    sourceSets {
        val commonMain by getting
        val jvmSharedMain by creating {
            dependsOn(commonMain)
            dependencies {
                api(project(":shared"))
                api(compose.runtime)
                api(compose.foundation)
                api(compose.material3)
                api(compose.ui)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.okhttp)
                implementation(libs.zxing.core)
            }
        }
        val androidMain by getting {
            dependsOn(jvmSharedMain)
            dependencies {
                implementation(libs.androidx.core.ktx)
                implementation(libs.androidx.activity.compose)
                implementation(libs.coil.compose)
                implementation(libs.play.services.auth)
                implementation(libs.kotlinx.coroutines.android)
                implementation(libs.zxing.android.embedded.get().toString()) { isTransitive = false }
            }
        }
        val androidUnitTest by getting {
            dependencies {
                implementation(libs.junit)
                implementation(libs.robolectric)
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.okhttp.mockwebserver)
                implementation(libs.androidx.room.testing)
                implementation(project.dependencies.platform(libs.androidx.compose.bom))
                implementation(libs.androidx.ui.test.junit4)
            }
        }
        val desktopMain by getting {
            dependsOn(jvmSharedMain)
            dependencies {
                implementation(compose.desktop.common)
                api(project(":android-shims"))
                implementation(libs.kotlinx.coroutines.swing)
            }
            // Fonts, scene paintings and the guide/emoji assets are Android resources; the desktop
            // reads the very same files from its classpath.
            resources.srcDir("src/androidMain/res")
            resources.srcDir("src/androidMain/assets")
        }
    }
}

android {
    namespace = "com.iambishistha.omanote.ui"
    compileSdk = 37
    compileSdkMinor = 1
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    // Room's MigrationTestHelper reads the exported schemas as assets; unit tests see the debug assets.
    sourceSets["debug"].assets.srcDir("$rootDir/app/schemas")
    // The test activity without an action bar (see the file).
    sourceSets["debug"].manifest.srcFile("src/androidDebug/AndroidManifest.xml")
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.forkEvery = 1
            // Each class starts its own Robolectric: the long part of the suite, so it spreads out.
            it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 4).coerceIn(2, 5)
            if (project.hasProperty("gallery")) {
                it.systemProperty("gallery", "1")
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            }
        }
    }
}

dependencies {
    // Compose's test rule needs a ComponentActivity in the test manifest.
    debugImplementation(libs.androidx.ui.test.manifest)
}
