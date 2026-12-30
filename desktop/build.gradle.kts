/**
 * The desktop shell — the first, deliberately small slice of Step 3 (`docs/desktop-workstation.md`).
 *
 * It consumes `mobix-core` (the document model, the `.xopp` / `.mobix` codecs) and paints pages with
 * Compose Multiplatform on Skiko, so it is a second **shell** over one implementation rather than a
 * fork. It does not yet share the editor: the Android `render`, `ui`, `tabs` and `io` packages are
 * Android-bound, and each shared piece moves into `mobix-core` as its own task
 * (`step-3-desktop-workstation` in `FINISHED.toml`).
 */
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
}

val pdfiumTag = "chromium/8244"
val pdfiumCacheTag = "chromium-8244"
val pdfiumUrl = "https://github.com/bblanchon/pdfium-binaries/releases/download/$pdfiumTag/pdfium-win-x64.tgz"
val pdfiumSha256 = "10b05c6add7e0cdc5d675321b794215356c3ec48bff410c673d62a83538b798b"
val pdfiumResourcesRoot = layout.buildDirectory.dir("pdfium-resources")
val pdfiumWindowsDir = pdfiumResourcesRoot.map { it.dir("windows") }
val pdfiumArchiveCache = gradle.gradleUserHomeDir.resolve("caches/mobixournal-pdfium/$pdfiumCacheTag/pdfium-win-x64.tgz")

abstract class PreparePdfiumTask : DefaultTask() {
    @get:Inject
    abstract val archives: ArchiveOperations

    @get:Input
    abstract val pdfiumTag: Property<String>

    @get:Input
    abstract val pdfiumUrl: Property<String>

    @get:Input
    abstract val pdfiumSha256: Property<String>

    @get:Internal
    abstract val cacheArchivePath: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val winDir = outputDir.dir("windows").get().asFile
        winDir.mkdirs()
        val osName = System.getProperty("os.name").lowercase()
        val osArch = System.getProperty("os.arch").lowercase()
        if (!osName.contains("win") || osArch !in setOf("amd64", "x86_64")) {
            logger.lifecycle("Skipping PDFium download on $osName/$osArch (PDFBox fallback active)")
            return
        }
        val expectedSha = pdfiumSha256.get()
        val cacheFile = File(cacheArchivePath.get())
        if (!cacheFile.isFile || sha256Hex(cacheFile) != expectedSha) {
            cacheFile.parentFile?.mkdirs()
            val partFile = File(cacheFile.parentFile, "${cacheFile.name}.part")
            if (partFile.exists()) partFile.delete()
            logger.lifecycle("Downloading PDFium ${pdfiumTag.get()} from ${pdfiumUrl.get()}")
            downloadFile(pdfiumUrl.get(), partFile)
            val actual = sha256Hex(partFile)
            if (actual != expectedSha) {
                partFile.delete()
                throw GradleException("PDFium SHA-256 mismatch: expected $expectedSha, got $actual")
            }
            Files.move(partFile.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        val extracted = archives.tarTree(archives.gzip(cacheFile)).files
        val dll = extracted.firstOrNull { it.name == "pdfium.dll" }
            ?: throw GradleException("pdfium.dll not found inside $cacheFile")
        val targetDll = winDir.resolve("pdfium.dll")
        dll.copyTo(targetDll, overwrite = true)
        if (!targetDll.isFile || targetDll.length() == 0L) {
            throw GradleException("Extracted pdfium.dll is missing or empty: $targetDll")
        }
        val license = extracted.firstOrNull { it.name.equals("LICENSE", ignoreCase = true) }
        if (license != null) {
            license.copyTo(winDir.resolve("LICENSE-pdfium.txt"), overwrite = true)
        }
        val licensesDir = winDir.resolve("licenses")
        if (licensesDir.exists()) licensesDir.deleteRecursively()
        archives.tarTree(archives.gzip(cacheFile)).visit {
            if (!isDirectory && relativePath.segments.firstOrNull() == "licenses" && relativePath.segments.size >= 2) {
                val dest = licensesDir.resolve(relativePath.segments.drop(1).joinToString("/"))
                dest.parentFile?.mkdirs()
                copyTo(dest)
            }
        }
        if (!licensesDir.resolve("pdfium.txt").isFile) {
            throw GradleException("PDFium third-party licenses/pdfium.txt not found inside $cacheFile")
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun downloadFile(url: String, target: File) {
        var current = url
        repeat(8) {
            val conn = (URI(current).toURL().openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 30_000
                readTimeout = 120_000
                setRequestProperty("User-Agent", "MobiXournal-Gradle")
            }
            try {
                val code = conn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location")
                        ?: throw GradleException("PDFium redirect $code missing Location header from $current")
                    current = URI(current).resolve(location).toString()
                    return@repeat
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw GradleException("Failed to download PDFium archive ($code) from $current")
                }
                target.parentFile?.mkdirs()
                conn.inputStream.use { input ->
                    target.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
                }
                return
            } finally {
                conn.disconnect()
            }
        }
        throw GradleException("Too many redirects downloading PDFium archive from $url")
    }
}

val preparePdfium = tasks.register<PreparePdfiumTask>("preparePdfium") {
    pdfiumTag.set(this@Build_gradle.pdfiumTag)
    pdfiumUrl.set(this@Build_gradle.pdfiumUrl)
    pdfiumSha256.set(this@Build_gradle.pdfiumSha256)
    cacheArchivePath.set(pdfiumArchiveCache.absolutePath)
    outputDir.set(pdfiumResourcesRoot)
}


dependencies {
    implementation(project(":mobix-core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // Rasterising a page's PDF background needs the JVM PDFBox; the Android port cannot run here.
    implementation(libs.pdfbox)
    // The pen's pressure, tilt and the dial's ring are not in AWT's pointer stream; Wintab is.
    implementation(libs.jna)
    // The tablet records Opus in an Ogg container; this is the JVM decoder for it (`docs/audio.md`).
    implementation(libs.concentus)
    // Native Windows 11 CustomTitleBar support when running on JetBrains Runtime (automatic fallback otherwise).
    implementation(libs.jbr.api)
    testImplementation(libs.junit)
    testImplementation(compose.desktop.uiTestJUnit4)
    // The `.mobix` fixtures are shared through `mobix-core`'s test fixtures, so this shell's suite
    // opens the same synthetic notebook the core and app suites do instead of growing its own writer.
    testImplementation(testFixtures(project(":mobix-core")))
}

// `run` starts in the module directory by default; run from the repository root so a path argument
// like `--args="udiff.xopp"` means the file the reader is looking at.
tasks.withType<JavaExec>().configureEach {
    dependsOn(preparePdfium)
    workingDir = rootProject.projectDir
    systemProperty("mobixournal.pdfium.dir", pdfiumWindowsDir.get().asFile.absolutePath)
}

// The suite must not read or write the settings file of the **installed** window. `DesktopSettings`
// resolves `%APPDATA%\MobiXournal\desktop.properties` unless this property names another file, so a
// developer who has already moved the rail (or hidden the inspector) would otherwise change what a
// pixel test renders — the command-line test that clicks the lane's own rows failed that way once.
tasks.withType<Test>().configureEach {
    dependsOn(preparePdfium)
    systemProperty("mobixournal.pdfium.dir", pdfiumWindowsDir.get().asFile.absolutePath)
    systemProperty(
        "mobixournal.desktop.settings",
        layout.buildDirectory.file("test-settings/desktop.properties").get().asFile.absolutePath,
    )
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(preparePdfium)
}

compose.desktop {
    application {
        mainClass = "com.mobixournal.desktop.MainKt"

        nativeDistributions {
            packageName = "MobiXournal"
            appResourcesRootDir.set(pdfiumResourcesRoot)
            // The update check talks to GitHub through `java.net.http`, which is **not** in `java.base`: the
            // packaged app image is a jlink runtime built from what jpackage can see, and without this line
            // the runtime it ships has no `HttpClient` at all — the window died at startup with
            // `NoClassDefFoundError: java/net/http/HttpClient` while `:desktop:run` and the tests, on the
            // full JDK, were fine. The MSI installs this same image, so the installer inherits the fix.
            modules("java.net.http")
            // The window's **own** version line, starting at 1.0.0 and independent of the tablet app's
            // (2.3.0 in app/build.gradle.kts): two artifacts, two numbers, neither derived from the
            // other. It must stay numeric `X.Y.Z` — Compose writes it into the MSI's version resource
            // and Windows reads that as a number, so a suffix fails at packaging, not at review.
            // `scripts/todo.sh versions` prints and checks both lines.
            packageVersion = "1.7.2"
            // The app is **named** MobiXournal everywhere Windows asks for a name, and this line is one of
            // those places: jpackage writes it into the launcher's file description, which is what Task
            // Manager, the firewall prompt and Explorer's Details column show as the program — so a sentence
            // here renamed the application in three lists. It reads the product name; the sentence that
            // describes the product lives where a description is asked for (`desktop/installer/main.wxs`).
            description = "MobiXournal"
            // The same art as the tablet's launcher: without it the packaged .exe is stamped with the
            // JVM's own icon, so an app that draws a notebook wore a coffee cup in Explorer.
            //
            // No `targetFormats(Msi)` here: the installer is **authored** in `desktop/installer/main.wxs`,
            // wrapped in the setup executable `desktop/installer/Setup.cs`, and built by
            // `scripts/desktop-package.ps1`, because jpackage's MSI cannot offer the optional
            // `.mobix`/`.xopp` associations the feature tree carries (`docs/tools.md`, *Desktop installer*).
            // This block still describes the app image both the setup and the portable zip carry.
            windows {
                iconFile.set(project.file("icon/mobixournal.ico"))
            }
        }
    }
}
