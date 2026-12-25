plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.androidx.room.plugin) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.jetbrains.compose) apply false
}

// Kotlin lint: mistakes only (android/.editorconfig picks the rules), never formatting. What was
// already there when it was added is counted per file and rule in ktlint-known.txt, so only a file
// that gets worse fails.
//   ./gradlew ktlintCheck      ./gradlew ktlintCheck -Pktlint.accept   (rewrites the counts)
val ktlint: Configuration by configurations.creating
dependencies {
    ktlint(libs.ktlint.cli) { attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL)) } }
}
val ktlintReport = layout.buildDirectory.file("ktlint.txt")
val ktlintRun = tasks.register<JavaExec>("ktlintRun") {
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    args("**/src/**/*.kt", "!**/build/**", "--relative", "--log-level=none", "--reporter=plain,output=${ktlintReport.get().asFile}")
    inputs.files(fileTree(".") { include("*/src/**/*.kt") }).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(".editorconfig")
    outputs.file(ktlintReport)
    isIgnoreExitValue = true
}
tasks.register("ktlintCheck") {
    description = "Finds Kotlin mistakes (unused imports and the like) beyond those in ktlint-known.txt."
    group = "verification"
    dependsOn(ktlintRun)
    val report = ktlintReport
    val known = file("ktlint-known.txt")
    val accept = providers.gradleProperty("ktlint.accept").isPresent
    doLast {
        val line = Regex("""^(.+?):(\d+):\d+: (.*) \((standard:[\w-]+|[\w:-]+)\)$""")
        val lines = report.get().asFile.readLines()
        val found = lines.mapNotNull { line.find(it) }.groupBy { "${it.groupValues[4]} ${it.groupValues[1]}" }
        val summary = lines.filter { it.isNotBlank() && line.find(it) == null && !it.startsWith("Summary") && !it.startsWith("  ") }
        check(summary.isEmpty()) { "ktlint couldn't read something:\n${summary.joinToString("\n")}" }
        if (accept) {
            known.writeText(found.toSortedMap().map { "${it.value.size} ${it.key}\n" }.joinToString(""))
        }
        val allowed = known.readLines().filter { it.isNotBlank() }.associate { it.substringAfter(' ') to it.substringBefore(' ').toInt() }
        val worse = found.filter { it.value.size > (allowed[it.key] ?: 0) }
        if (worse.isNotEmpty()) {
            throw GradleException(
                "New Kotlin lint problems:\n" + worse.entries.joinToString("\n") { (key, hits) ->
                    "$key: ${hits.size}, was ${allowed[key] ?: 0}\n" + hits.joinToString("\n") { "  ${it.groupValues[1]}:${it.groupValues[2]} ${it.groupValues[3]}" }
                },
            )
        }
        logger.lifecycle("ktlint: nothing new (${found.values.sumOf { it.size }} known).")
    }
}
