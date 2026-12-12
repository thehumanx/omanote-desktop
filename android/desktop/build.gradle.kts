import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":ui"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.sqlite.bundled)
    implementation(libs.bouncycastle.pkix)
    implementation(libs.jmdns)
    // JmDNS logs through SLF4J; with no logger it prints a warning on every launch.
    runtimeOnly(libs.slf4j.nop)
    implementation(libs.zxing.core)
    // The update check and download (update/).
    implementation(libs.okhttp)
    // The link panel: Nucleus's window and its web view (WebKitGTK, WebView2, WKWebView).
    implementation(libs.nucleus.webview)
    implementation(libs.nucleus.application)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "com.iambishistha.omanote.desktop.MainKt"
        // Lets the app name its window class (WindowClass.kt), which docks match to its icon. X11 only.
        if (org.gradle.internal.os.OperatingSystem.current().isLinux) {
            jvmArgs += listOf("--add-opens", "java.desktop/sun.awt.X11=ALL-UNNAMED")
        }
        nativeDistributions {
            // Each runner builds its own system's formats (jpackage can't cross-build): .deb and
            // AppImage on Linux, .msi on Windows, .dmg on macOS. On any Linux, packageLinuxTarGz below.
            // Each system's own formats only: Compose refuses to configure macOS with AppImage listed.
            val os = org.gradle.internal.os.OperatingSystem.current()
            when {
                os.isMacOsX -> targetFormats(TargetFormat.Dmg)
                os.isWindows -> targetFormats(TargetFormat.Msi)
                else -> targetFormats(TargetFormat.Deb, TargetFormat.AppImage)
            }
            packageName = "omanote"
            packageVersion = "1.0.1"
            description = "A canvas for your thoughts"
            vendor = "omanote"
            // The whole Java runtime: JmDNS, TLS and the database each pull in modules a trimmed one can miss.
            includeAllModules = true
            linux {
                iconFile.set(project.file("packaging/omanote.png"))
                shortcut = true
                menuGroup = "Office"
                appCategory = "Office"
                debMaintainer = "hello@omanote.com"
            }
            windows {
                iconFile.set(project.file("packaging/omanote.ico"))
                // Fixed for good: the next version's .msi upgrades this one in place instead of installing beside it.
                upgradeUuid = "7367ecf3-b419-478a-9b6f-a667684cd2fe"
                // Installs for the user, with no admin prompt, so the updater can run the next .msi itself.
                perUserInstall = true
                menu = true
                menuGroup = "omanote"
                shortcut = true
            }
            macOS {
                iconFile.set(project.file("packaging/omanote.icns"))
                bundleID = "com.omanote.desktop"
                appCategory = "public.app-category.productivity"
                infoPlist {
                    // macOS 15+ blocks local-network access without these, and Wi-Fi sync finds nothing.
                    extraKeysRawXml = """
                        <key>NSLocalNetworkUsageDescription</key>
                        <string>omanote finds your paired phone on this Wi-Fi to sync with it.</string>
                        <key>NSBonjourServices</key>
                        <array>
                            <string>_omanote._tcp</string>
                        </array>
                    """.trimIndent()
                }
            }
        }
    }
}

// Java's windowing draws only the window's first size under a tiling Wayland compositor
// (Hyprland, sway) unless it is told the window manager doesn't reparent: the rest stays black.
tasks.withType<JavaExec>().configureEach {
    environment("_JAVA_AWT_WM_NONREPARENTING", "1")
}

// On Linux, packageDistributionForCurrentOS makes the app folder (packageAppImage) and the .deb,
// which jpackage builds from that same folder. Gradle 9 refuses the pair unless their order is
// declared, so the .deb (and .rpm) come after the folder.
tasks.matching { it.name == "packageDeb" || it.name == "packageRpm" }.configureEach {
    mustRunAfter("packageAppImage")
}

// For any Linux (Arch included): the app with its own Java runtime, an install script and a menu
// entry, as omanote-<version>-linux-x64.tar.gz in build/compose/binaries.
val packageLinuxTarGz by tasks.registering(Tar::class) {
    group = "compose desktop"
    description = "Packs the app, its runtime and an installer script into a .tar.gz."
    dependsOn("createDistributable")
    val version = "1.0.1"
    archiveFileName.set("omanote-$version-linux-x64.tar.gz")
    destinationDirectory.set(layout.buildDirectory.dir("compose/binaries/main/tar"))
    compression = Compression.GZIP
    into("omanote-$version") {
        from(layout.buildDirectory.dir("compose/binaries/main/app/omanote"))
        from("packaging") {
            include("install.sh", "omanote.desktop", "omanote.png", "README.txt")
        }
    }
}

// Failures print in full (message and cause) in CI's log, which keeps no test reports.
tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true
    }
}
