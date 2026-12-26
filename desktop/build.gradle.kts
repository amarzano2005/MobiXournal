/**
 * The desktop shell — the first, deliberately small slice of Step 3 (`docs/desktop-workstation.md`).
 *
 * It consumes `mobix-core` (the document model, the `.xopp` / `.mobix` codecs) and paints pages with
 * Compose Multiplatform on Skiko, so it is a second **shell** over one implementation rather than a
 * fork. It does not yet share the editor: the Android `render`, `ui`, `tabs` and `io` packages are
 * Android-bound, and each shared piece moves into `mobix-core` as its own task
 * (`step-3-desktop-workstation` in `FINISHED.toml`).
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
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
    workingDir = rootProject.projectDir
}

// The suite must not read or write the settings file of the **installed** window. `DesktopSettings`
// resolves `%APPDATA%\MobiXournal\desktop.properties` unless this property names another file, so a
// developer who has already moved the rail (or hidden the inspector) would otherwise change what a
// pixel test renders — the command-line test that clicks the lane's own rows failed that way once.
tasks.withType<Test>().configureEach {
    systemProperty(
        "mobixournal.desktop.settings",
        layout.buildDirectory.file("test-settings/desktop.properties").get().asFile.absolutePath,
    )
}

compose.desktop {
    application {
        mainClass = "com.mobixournal.desktop.MainKt"

        nativeDistributions {
            packageName = "MobiXournal"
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
