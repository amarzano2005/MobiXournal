package com.mobixournal.guards

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The suites CI actually runs, as a ratchet: **a module that carries tests must be named by a
 * workflow line**, or its tests are a claim nobody checks.
 *
 * This exists because the build can look green while a whole module is unexecuted. The suites of the
 * three modules do not share a task name — the Android app has `testDebugUnitTest`, the plain JVM
 * modules have `test` — so a workflow that names one of them (`./gradlew testDebugUnitTest`) runs
 * that one module and silently reports success for the rest. That is exactly how `mobix-core`, which
 * owns the `.xopp`/`.mobix` codecs, the document model and `FormatDriftTest`, came to have no CI run
 * at all: every step was correct, and the module was simply never mentioned.
 *
 * Nothing else can catch this. `DocsGuardTest` reads docs, `SourceStructureTest` reads sizes, and a
 * green check says only "what ran, passed". So the set of modules with a test source set is read from
 * `settings.gradle.kts` and compared against the Gradle lines of `.github/workflows/`; a new module
 * joins the build and the next CI run refuses to start until it is named too. The local front doors
 * (`scripts/build.sh`, `scripts/host-build.sh`) default to the same two suites so the gap is not
 * merely moved to the pre-push loop — and both compile the instrumented tests as well, which is the
 * same gate from the side nothing on either runner can execute.
 */
class CiCoverageTest {

    /** Modules whose suites CI must run: those that actually carry a test source set. */
    @Test
    fun `a module with tests is run by CI`() {
        val modules = testedModules()

        // A settings parser that silently found nothing would make the check below vacuous, so the
        // list is pinned: both shells carry tests, and so does the core every format claim rests on.
        assertTrue("settings.gradle.kts named no tested modules at all", modules.size >= 3)
        assertTrue("mobix-core is not among the tested modules: $modules", "mobix-core" in modules)

        val lines = gradleLines()
        val missing = modules.filterNot { module -> runsModule(lines, module) }
        assertTrue(
            "these modules carry tests that no CI run executes: $missing\n" +
                "name them in .github/workflows/build.yml, e.g. " +
                "`./gradlew :app:testDebugUnitTest :mobix-core:test`",
            missing.isEmpty(),
        )
    }

    /**
     * The **instrumented** half, which the check above cannot see: `src/androidTest` is not a suite any
     * CI task runs (no runner here has a device), but it is code, and code that stops compiling is a
     * broken claim whatever executes it. It is compiled by a named Gradle line, and this asserts that
     * the line is there — otherwise the gate is as deletable as the absence was.
     */
    @Test
    fun `an instrumented source set is compiled by CI`() {
        val instrumented = modules().filter { File(repoRoot(), "$it/src/androidTest").isDirectory }
        assertTrue(
            "no module carries an instrumented source set: this guard would pass vacuously",
            instrumented.isNotEmpty(),
        )

        val lines = gradleLines()
        val uncompiled = instrumented.filterNot { module ->
            lines.any { it.contains(":$module:compile") && it.contains("AndroidTestKotlin") }
        }
        assertTrue(
            "these modules have instrumented tests that no CI run compiles: $uncompiled\n" +
                "name the task in .github/workflows/build.yml, e.g. " +
                "`./gradlew :app:compileDebugAndroidTestKotlin`",
            uncompiled.isEmpty(),
        )
    }

    /**
     * The **local** front doors run the same gate, so the instrumented-test compile is not a CI-only
     * rule that the pre-push loop skips: both default to it, and losing it there fails this test
     * rather than showing up as an `androidTest` that only Android Studio notices.
     */
    @Test
    fun `the local front doors compile the instrumented tests`() {
        val doors = listOf("scripts/build.sh", "scripts/host-build.sh")
        val compilePattern = Regex("""compile\w*DebugAndroidTestKotlin""")
        val problems = doors.filterNot { door ->
            File(repoRoot(), door).takeIf { it.isFile }?.readText()
                ?.let { compilePattern.containsMatchIn(it) } == true
        }
        assertTrue(
            "these front doors no longer compile the instrumented tests in their default tasks: " +
                "$problems — a broken `androidTest` would then fail the first CI run instead of the loop",
            problems.isEmpty(),
        )
    }

    /**
     * The other direction, so the check above cannot be blinded by a rewrite: if the workflow stops
     * being readable as Gradle invocations it would report "nothing missing" for a file that no longer
     * builds anything.
     */
    @Test
    fun `the workflow lines this guard reads are real gradle invocations`() {
        val lines = gradleLines()
        assertTrue("no gradle invocation found under .github/workflows", lines.isNotEmpty())
        assertTrue(
            "the desktop suite is not among the workflow's gradle lines: $lines",
            lines.any { it.contains(":desktop:test") },
        )
    }

    /**
     * Whether some line runs [module]'s suite. `:${module}:test` also matches `:${module}:testDebugUnitTest`,
     * which is the Android module's name for the same thing; a line that *excludes* the task (`-x`)
     * is not one that runs it.
     */
    private fun runsModule(lines: List<String>, module: String): Boolean = lines.any { line ->
        line.contains(":$module:test") && !line.contains("-x :$module:test")
    }

    /** Every module declared by `settings.gradle.kts`. */
    private fun modules(): List<String> =
        Regex("""include\(":([^"]+)"\)""")
            .findAll(File(repoRoot(), "settings.gradle.kts").readText())
            .map { it.groupValues[1] }
            .toList()

    /** Every module declared by `settings.gradle.kts` that holds a test source set (`src/test*`). */
    private fun testedModules(): List<String> =
        modules().filter { module -> hasTests(File(repoRoot(), "$module/src")) }

    private fun hasTests(src: File): Boolean =
        src.listFiles().orEmpty().any { it.isDirectory && it.name.startsWith("test") }

    /**
     * The `gradlew` invocations of every workflow file, comment lines dropped — a commented-out command
     * must not count as running anything.
     */
    private fun gradleLines(): List<String> =
        File(repoRoot(), ".github/workflows").listFiles().orEmpty()
            .filter { it.isFile && (it.extension == "yml" || it.extension == "yaml") }
            .flatMap { it.readLines() }
            .map { it.trim() }
            .filter { line ->
                !line.startsWith("#") && (line.contains("gradlew") || line.startsWith("./gradle "))
            }

    /** The repository root: the nearest ancestor that holds `AGENTS.md` and `docs/`. */
    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}: this test must run inside the repo")
    }
}
