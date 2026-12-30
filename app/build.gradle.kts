plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

/** Test-only handle on the raw pdfbox-android AAR, so its bundled assets can be extracted below. */
val pdfboxAar: Configuration by configurations.creating { isTransitive = false }

android {
    namespace = "com.mobixournal"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mobixournal"
        minSdk = 26
        targetSdk = 36
        // The tablet app's own line, at 2.0.0. The Windows window numbers itself separately
        // (desktop/build.gradle.kts, from 1.0.0): no version is derived from the other, and
        // `scripts/todo.sh versions` reads both.
        versionCode = 27
        versionName = "2.7.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("MOBIX_ANDROID_KEYSTORE_FILE")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("MOBIX_ANDROID_STORE_PASSWORD")
                keyAlias = System.getenv("MOBIX_ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("MOBIX_ANDROID_KEY_PASSWORD")
            }
        }
    }
    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("boolean", "ENABLE_IN_APP_UPDATER", "true")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "ENABLE_IN_APP_UPDATER", "false")
        }
    }
    buildTypes {
        release {
            val fastRelease = providers.gradleProperty("mobix.fastRelease")
                .map { it.toBoolean() }
                .getOrElse(false)
            isMinifyEnabled = !fastRelease
            isShrinkResources = !fastRelease
            if (!System.getenv("MOBIX_ANDROID_KEYSTORE_FILE").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            // PDFBox's font parser logs through android.util.Log; without this, loading a TTF in a
            // JVM unit test throws "not mocked" instead of returning a no-op.
            isReturnDefaultValues = true
        }
    }
    sourceSets.getByName("test") {
        resources.srcDir(layout.buildDirectory.dir("generated/pdfboxTestResources"))
    }
}

dependencies {
    // The document model, codecs and ink/paper geometry shared with the desktop shell.
    implementation(project(":mobix-core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.input.motionprediction)
    implementation(libs.androidx.graphics.core)
    implementation(libs.pdfbox.android)
    implementation(libs.mlkit.digital.ink)
    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    // `SyntheticNotebook`, the real `.mobix` fixture the I/O and render suites open.
    testImplementation(testFixtures(project(":mobix-core")))

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.espresso.core)

    pdfboxAar(libs.pdfbox.android)
}

// PDFBox ships its CMap/glyph-list data in the AAR's `assets/`, which it reaches through Android's
// AssetManager at runtime. JVM unit tests have no AssetManager, so PDFBox falls back to loading the
// same paths off the classpath — extract the AAR assets into the unit-test resources so font
// embedding (PDType0Font, "Identity-H") works in `testDebugUnitTest` the way it does on device.
abstract class ExtractPdfboxAssetsTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val aarFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val archiveOperations: ArchiveOperations

    @get:Inject
    abstract val fileSystemOperations: FileSystemOperations

    @TaskAction
    fun extract() {
        val aar = aarFiles.singleFile
        fileSystemOperations.sync {
            from(archiveOperations.zipTree(aar)) {
                include("assets/**")
                eachFile { path = path.removePrefix("assets/") }
            }
            into(outputDir)
            includeEmptyDirs = false
        }
    }
}

val extractPdfboxAssets by tasks.registering(ExtractPdfboxAssetsTask::class) {
    aarFiles.from(pdfboxAar)
    outputDir.set(layout.buildDirectory.dir("generated/pdfboxTestResources"))
}

androidComponents.onVariants { variant ->
    tasks.matching { it.name == "process${variant.name.replaceFirstChar(Char::uppercase)}UnitTestJavaRes" }
        .configureEach { dependsOn(extractPdfboxAssets) }
}

// The documentation guards (`DocsGuardTest`, `SourceStructureTest`) read `docs/` and the source tree
// off disk at run time, and Gradle cannot see that: without declaring them, editing a doc leaves the
// test task UP-TO-DATE, so the guard that exists to catch a stale doc never runs against the doc that
// just changed. Measured: `touch docs/codebase.md && scripts/host-build.sh testDebugUnitTest` reported
// UP-TO-DATE in 4 s. Declaring the docs as inputs makes a doc edit re-run the guards here instead of in
// whatever clean build happens to come next. (`src/main/java` and `mobix-core` need no entry: a source
// change there alters the compiled classes, which the test task already tracks. `desktop/` is read by
// the same guard but is not a dependency of this module, so its own edit needs the entry. `AGENTS.md`
// and `README.md` are read by the same guards (`DocClaimsTest`, and the code-file check), so they are
// entries of their own: a front-door edit that skipped them would leave the guards unrun too.)
tasks.withType<Test>().configureEach {
    inputs.dir(rootProject.file("docs"))
        .withPropertyName("documentation")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file("desktop/src/main/java"))
        .withPropertyName("desktopSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(rootProject.file("AGENTS.md"), rootProject.file("README.md"))
        .withPropertyName("frontDoorDocs")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file(".agents/skills"))
        .withPropertyName("agentSkills")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(rootProject.fileTree(rootProject.projectDir) {
        include("**/AGENTS.md", "**/AGENTS.override.md")
        exclude("**/build/**", "**/.git/**", "**/.gradle*/**", "**/node_modules/**")
    })
        .withPropertyName("agentInstructionFiles")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file("scripts/todo"))
        .withPropertyName("taskInstructionTools")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(rootProject.file(".github/workflows/build.yml"))
        .withPropertyName("instructionCi")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
