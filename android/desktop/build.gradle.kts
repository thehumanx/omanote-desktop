import org.jetbrains.compose.desktop.application.dsl.AotMode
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
    // libc's setenv, so GTK (started inside this process) gets the desktop's cursor theme: CursorTheme.kt.
    implementation(libs.jna)
    implementation(libs.nucleus.application)
    // Reminders with Done and Snooze (SystemNotifiers.kt); Linux uses notify-send.
    implementation(libs.nucleus.notification.windows)
    implementation(libs.nucleus.notification.macos)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(compose.desktop.uiTestJUnit4)
}

// How Google knows omanote on a computer (docs/google-calendar-apps.md). Not in the repo: Gradle
// properties (~/.gradle/gradle.properties) or environment variables. Without them the app builds
// as usual and Settings doesn't offer Google Calendar.
val googleClient by tasks.registering(WriteProperties::class) {
    destinationFile.set(layout.buildDirectory.file("generated/google/google-client.properties"))
    for (name in listOf("id", "secret")) {
        property(name, providers.gradleProperty("omanote.google.desktop.$name").orElse(providers.environmentVariable("OMANOTE_GOOGLE_DESKTOP_${name.uppercase()}")).orElse(""))
    }
}
sourceSets.main { resources.srcDir(files(layout.buildDirectory.dir("generated/google")).builtBy(googleClient)) }

// The Java inside the desktop app: 25, the long-term version after 21, whose launcher crashed in a helper
// process at every start on Linux (JDK-8274856, fixed in 22).
val shippedJava = 25
val shippedJavaHome: String? = runCatching {
    javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(shippedJava)) }.get().metadata.installationPath.asFile.absolutePath
}.getOrNull()

// The date every jar in the packaged app gets (2020-01-01, in seconds) before its start-up cache is made. The
// app puts it back where an installer changed it (StartupCache.kt). Long past, so Windows never takes a jar for
// one its owner edited, which an update would then leave in place.
val jarDate = 1_577_836_800L

compose.desktop {
    application {
        mainClass = "com.iambishistha.omanote.desktop.MainKt"
        // The app ships its own Java, whatever JDK runs Gradle. Without that one installed, Gradle's own,
        // so builds that don't package still configure; checkShippedJava stops the ones that do.
        shippedJavaHome?.let { javaHome = it }
        // The release build (createReleaseDistributable, packageReleaseDistributionForCurrentOS) runs
        // the packaged app once (Main.kt's training run) and keeps the classes it loaded as app.aot, which
        // every launch maps instead of loading and linking them again. Java uses it only while the jars keep
        // their dates (jarDate), so what copies the app keeps them where it can (packageLinuxTarGz, install.sh, release.yml).
        // On an installed Linux copy, content on screen: 0.74 s with it, 2.3 s without.
        buildTypes.release {
            // ProGuard measured -3% start, -14 MB, -25 MB installed: within noise, and it breaks sync's
            // certificates (Bouncy Castle's signed jars fail their digest once rewritten). Off.
            proguard { isEnabled.set(false) }
            aot { mode = AotMode.AotPrebuild }
        }
        // Skia, the database and the window load their own native code, which Java 24 and later warn about unless told.
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        jvmArgs += "-Domanote.jarDate=$jarDate"
        // Java's own warnings go to standard error. On standard output, where it puts them, they'd come
        // before the answer the browser's extension reads there (BrowserHelper.kt), and it would refuse it.
        jvmArgs += listOf("-Xlog:disable", "-Xlog:all=warning:stderr")
        // Lets the app name its window class (WindowClass.kt), which docks match to its icon. X11 only.
        if (org.gradle.internal.os.OperatingSystem.current().isLinux) {
            jvmArgs += listOf("--add-opens", "java.desktop/sun.awt.X11=ALL-UNNAMED")
        }
        nativeDistributions {
            // Each runner builds its own system's formats (jpackage can't cross-build): .deb on
            // Linux, .msi on Windows, .dmg on macOS. On any Linux, packageLinuxTarGz below.
            val os = org.gradle.internal.os.OperatingSystem.current()
            when {
                os.isMacOsX -> targetFormats(TargetFormat.Dmg)
                os.isWindows -> targetFormats(TargetFormat.Msi)
                // Not AppImage: Compose's writes the app folder again without its start-up cache, before the
                // .deb is made from it. release.yml wraps that folder into the real AppImage.
                else -> targetFormats(TargetFormat.Deb)
            }
            packageName = "omanote"
            packageVersion = "1.2.1"
            description = "A canvas for your thoughts"
            vendor = "omanote"
            // The whole Java runtime: JmDNS, TLS and the database each pull in modules a trimmed one can miss.
            // All but Java's own packaging tools: Temurin comes without the files (jmods) to pack those again,
            // and `includeAllModules` asks for them.
            shippedJavaHome?.let { home ->
                val all = Regex("MODULES=\"(.+)\"").find(file("$home/release").readText())!!.groupValues[1].split(" ")
                modules(*(all - setOf("jdk.jlink", "jdk.jpackage")).toTypedArray())
            }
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
                // Reminders name this shortcut to Windows by its place (WindowsToasts in SystemNotifiers.kt).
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

// A release never quietly ships another Java.
val checkShippedJava by tasks.registering {
    val found = shippedJavaHome != null
    val wanted = shippedJava
    doLast { if (!found) throw GradleException("The desktop app ships Java $wanted, and Gradle can't find a JDK $wanted. Install one (README.md), or see what it finds: ./gradlew javaToolchains") }
}
tasks.matching { it.name == "createReleaseDistributable" || it.name == "createReleaseRuntimeImage" }.configureEach { dependsOn(checkShippedJava) }

// The jars get their date once the app's folder is made, before its start-up cache is made from them.
tasks.matching { it.name == "createReleaseDistributableImpl" }.configureEach {
    val date = jarDate
    val app = layout.buildDirectory.dir("compose/binaries/main-release/app")
    doLast { app.get().asFile.walk().filter { it.extension == "jar" }.forEach { check(it.setLastModified(date * 1000)) { "Can't date $it" } } }
}

// Java's windowing draws only the window's first size under a tiling Wayland compositor
// (Hyprland, sway) unless it is told the window manager doesn't reparent: the rest stays black.
tasks.withType<JavaExec>().configureEach {
    environment("_JAVA_AWT_WM_NONREPARENTING", "1")
}

// For any Linux (Arch included): the app with its own Java runtime, an install script and a menu
// entry, as omanote-<version>-linux-x64.tar.gz in build/compose/binaries.
val packageLinuxTarGz by tasks.registering(Tar::class) {
    group = "compose desktop"
    description = "Packs the app, its runtime and an installer script into a .tar.gz."
    dependsOn("createReleaseDistributable")
    val version = "1.2.1"
    archiveFileName.set("omanote-$version-linux-x64.tar.gz")
    destinationDirectory.set(layout.buildDirectory.dir("compose/binaries/main-release/tar"))
    compression = Compression.GZIP
    // Gradle 9 would give every file the same date and none leave to run: app.aot counts on the real dates.
    isPreserveFileTimestamps = true
    useFileSystemPermissions()
    into("omanote-$version") {
        from(layout.buildDirectory.dir("compose/binaries/main-release/app/omanote"))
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
