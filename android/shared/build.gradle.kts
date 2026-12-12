plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room.plugin)
}

// Android and desktop are both JVMs, so the shared code lives in one JVM source set
// (jvmShared) that both targets build on: java.time, java.io and OkHttp stay usable.
kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    jvm("desktop") {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        val commonMain by getting
        val jvmSharedMain by creating {
            dependsOn(commonMain)
            dependencies {
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
                api(libs.androidx.room.runtime)
            }
        }
        val androidMain by getting { dependsOn(jvmSharedMain) }
        val desktopMain by getting {
            dependsOn(jvmSharedMain)
            dependencies { implementation(libs.androidx.sqlite.bundled) }
        }

        val commonTest by getting
        val jvmSharedTest by creating {
            dependsOn(commonTest)
            dependencies {
                implementation(libs.junit)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        val desktopTest by getting {
            dependsOn(jvmSharedTest)
            dependencies { implementation(libs.bouncycastle.pkix) }
        }
    }
}

android {
    namespace = "com.iambishistha.omanote.shared"
    compileSdk = 37
    compileSdkMinor = 1
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Room's schema history stays where the Android migration tests read it.
room {
    schemaDirectory("$rootDir/app/schemas")
}

dependencies {
    add("kspAndroid", libs.androidx.room.compiler)
    add("kspDesktop", libs.androidx.room.compiler)
}
