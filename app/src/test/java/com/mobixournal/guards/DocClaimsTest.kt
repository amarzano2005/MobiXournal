package com.mobixournal.guards

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The docs' **drift** guard: the statements no other check can witness.
 *
 * `DocsGuardTest` enforces the shape of the doc set — the budget, the index, the headings, the links,
 * the code files and task ids a doc names. What it cannot see is a sentence that is simply no longer
 * true: a doc calling the PC window *read-only* weeks after it learned to save, a Settings spoke listing
 * nine sections while the enum has ten, a test named in a doc that was renamed. Those have no broken
 * link and no missing file, so they survive review and mislead the next reader — they did exactly that
 * here twice, which is why they are now checked:
 *
 *  - **[FORBIDDEN]** — sentences that were false once and must not come back. Adding one is a decision
 *    to state (the same rule as `proseThatLooksLikeATaskId` and the source-size ceilings).
 *  - **the Settings parity test** — the doc's section list is derived from `DesktopSettingSection`, so
 *    a section added to the window fails the build until the doc names it. This is the model for the
 *    other enumerable facts: anything the code lists, the doc's list is derived from, not retyped.
 *  - **the test-class check** — a doc naming `DesktopSomethingTest` names a class that exists.
 *  - **the writing standard** — `docs/writing-docs.md` keeps the vocabulary, the phases and the Definition
 *    of Done every doc task follows, and both front doors keep pointing at it.
 */
class DocClaimsTest {

    /**
     * Sentences that were false in this repo, and the near-variants of them.
     *
     * Each entry is a literal fragment, matched case-insensitively on one line. They describe a
     * capability the code has (or no longer has) — a rename cannot catch them, so they live here.
     */
    private val forbidden = listOf(
        Claim(
            "read-only",
            "the desktop window opens, paints, edits, saves and exports; calling it read-only is the " +
                "sentence this guard exists for — describe what it does, or link " +
                "desktop-workstation.md",
            onlyAbout = "desktop",
        ),
        Claim(
            "does not edit",
            "the `desktop/` window edits ink, figures, living elements, text and the selection",
        ),
        Claim(
            "still to come",
            "the window's selection, its action bar and the in-place editors for tables, graphs and " +
                "circuits all exist; the README called them this long after they landed, which reads as a " +
                "missing feature — describe what is there, and name what is not in TODO.toml",
        ),
        Claim(
            "feasibility proof",
            "the `desktop/` window is the second shell of the product, not a demonstration: it opens, " +
                "edits, saves and exports the same documents the tablet does (docs/codebase.md owns the " +
                "identity statement, docs/desktop-workstation.md the window)",
        ),
        Claim(
            "Android app is the product",
            "two shells share one core — naming the Android app *the* product writes the PC window out " +
                "of the product it belongs to",
        ),
        Claim(
            "companion for Android",
            "the app is not an Android companion to another editor: the document lives in its own native " +
                "format and two shells open it (docs/codebase.md)",
        ),
        Claim(
            "one self-contained file",
            "a `.mobix` may leave a PDF or picture background as a reference it does not carry, and it " +
                "never bundles a font: `mobix-format.md` → *What a file may leave outside itself* says what " +
                "always travels inside and what may not",
        ),
        Claim(
            "not checked in",
            "`udiff.xopp` and `bhm_prior.pdf` are committed at the repo root and the README hands the first " +
                "of them to a new user as a document to open; a doc calling a sample absent sends its " +
                "reader looking for something that is right there",
        ),
    )

    @Test
    fun forbiddenStatementsStayOut() {
        val found = mutableListOf<String>()
        for (file in prose()) {
            file.readLines().forEachIndexed { i, line ->
                // A claim is an assertion about what the app does; `read-only` in backticks is a mention
                // of the word (this guard's own documentation quotes it), so code spans do not count.
                val prose = line.replace(Regex("`[^`]*`"), " ")
                for (claim in forbidden) {
                    if (!prose.contains(claim.text, ignoreCase = true)) continue
                    val context = claim.onlyAbout
                    if (context != null && !prose.contains(context, ignoreCase = true)) continue
                    found += "${file.name}:${i + 1} -> \"${claim.text}\" (${claim.why})"
                }
            }
        }
        assertTrue(
            "these docs restate something that is no longer true:\n  " + found.joinToString("\n  "),
            found.isEmpty(),
        )
    }

    /**
     * The window's Settings doc lists the sections the window **has**.
     *
     * Both sides come from `SettingsSections.kt`: the titles are parsed from the enum and the count from
     * its size, so adding a section (or dropping one) fails here until `desktop-settings.md` says so.
     * This is the shape to copy for the next enumerable fact — a doc's list derived from the code's list,
     * never retyped beside it.
     */
    @Test
    fun theSettingsSpokeListsEverySectionTheWindowHas() {
        val enum = desktopSettingsEnum()
        assertTrue("the Settings enum could not be read — did `SettingsSections.kt` move?", enum.isNotEmpty())
        val doc = File(repoRoot(), "docs/desktop-settings.md").readText()
        val missing = enum.filter { it !in doc }
        assertTrue(
            "the window has these Settings sections and `desktop-settings.md` does not name them: " +
                missing + " — add them to the doc's list",
            missing.isEmpty(),
        )
        val countWords = listOf(
            "no", "one", "two", "three", "four", "five", "six",
            "seven", "eight", "nine", "ten", "eleven", "twelve",
        )
        val word = countWords.getOrNull(enum.size)
        assertTrue(
            "`desktop-settings.md` states the section count in words; extend the table in this test " +
                "for ${enum.size} sections",
            word != null,
        )
        assertTrue(
            "`desktop-settings.md` must say the window's index is **$word sections** (it has " +
                "${enum.size})",
            "**$word sections**" in doc,
        )
    }

    /** One number a page quotes, the phrase that must carry it, and the guard whose constant it is. */
    private data class QuotedNumber(val file: String, val phrase: String, val why: String)

    /** [value] with a space between each group of three digits, the way these pages write 1 400. */
    private fun thousands(value: Long): String =
        value.toString().reversed().chunked(3).joinToString(" ").reversed()

    /**
     * [text] with every run of whitespace collapsed to one space.
     *
     * A page wraps its lines where the column ends, so the sentence a reader sees and the bytes in the
     * file are not the same thing: comparing raw text made a re-wrap look like a changed number. The
     * comparison is about the words and the numbers, never about where the author put a newline.
     */
    private fun unwrapped(text: String): String = text.replace(Regex("\\s+"), " ").trim()

    /**
     * The numbers the docs quote are the numbers their guards hold.
     *
     * A budget retyped in prose drifts the moment the guard moves, and this repo has paid for it twice:
     * one page counted eight packages above a table of eleven, and `rendering.md` quoted a cache size its
     * own code had left behind. So the phrase each page must contain is **built from the constant**, not
     * written out — raise `DOC_PAGE_LINE_BUDGET` and this fails until every page follows, which is the
     * moment the author wanted the reminder rather than a reader months later.
     */
    @Test
    fun theNumbersTheDocsQuoteComeFromTheirGuard() {
        val budget = DOC_PAGE_LINE_BUDGET
        val claims = listOf(
            QuotedNumber(
                "docs/architecture.md",
                "a spoke passes $budget lines",
                "the page budget that DocsGuardTest enforces",
            ),
            QuotedNumber(
                "docs/testing.md",
                "every doc fits its **$budget-line** budget",
                "the page budget that DocsGuardTest enforces",
            ),
            QuotedNumber(
                "docs/writing-docs.md",
                "the $budget-line budget",
                "the page budget that DocsGuardTest enforces",
            ),
            QuotedNumber(
                "docs/testing.md",
                "capped at ${thousands(README_WORD_BUDGET.toLong())} words total",
                "README_WORD_BUDGET, which DocsGuardTest enforces",
            ),
            QuotedNumber(
                "docs/testing.md",
                "no paragraph of running prose past ${thousands(PROSE_PARAGRAPH_CHAR_BUDGET.toLong())} characters",
                "PROSE_PARAGRAPH_CHAR_BUDGET, which DocsGuardTest enforces",
            ),
            QuotedNumber(
                "docs/testing.md",
                "and $README_BULLET_CHAR_BUDGET visible characters per bullet item",
                "README_BULLET_CHAR_BUDGET, which DocsGuardTest enforces",
            ),
            QuotedNumber(
                "docs/writing-docs.md",
                "walls of ${thousands(PROSE_PARAGRAPH_CHAR_BUDGET.toLong())} characters for prose and " +
                    "${thousands(DOC_LINE_CHAR_BUDGET.toLong())} for a line",
                "PROSE_PARAGRAPH_CHAR_BUDGET and DOC_LINE_CHAR_BUDGET, which DocsGuardTest enforces",
            ),
            QuotedNumber(
                "docs/releasing.md",
                "at most $RELEASE_NOTE_LINES lines",
                "RELEASE_NOTE_LINES, which DocsGuardTest enforces",
            ),
            QuotedNumber(
                "docs/agent-workflow.md",
                "project-instruction budget is ${thousands(INSTRUCTION_CHAIN_BUDGET_BYTES / 1024)} KiB",
                "INSTRUCTION_CHAIN_BUDGET_BYTES, which AgentInstructionsTest enforces",
            ),
            QuotedNumber(
                "docs/code-structure.md",
                "Past **$SOURCE_FILE_LINE_BUDGET lines** it is a mono-file",
                "SOURCE_FILE_LINE_BUDGET, which SourceStructureTest enforces",
            ),
            QuotedNumber(
                "docs/code-structure.md",
                "Past **$SOURCE_FUNCTION_LINE_BUDGET lines** it is extracted",
                "SOURCE_FUNCTION_LINE_BUDGET, which SourceStructureTest enforces",
            ),
        )
        val drifted = mutableListOf<String>()
        for (claim in claims) {
            val text = unwrapped(File(repoRoot(), claim.file).readText())
            if (unwrapped(claim.phrase) !in text) {
                drifted += "${claim.file} no longer says \"${claim.phrase}\" (${claim.why})"
            }
        }
        assertTrue(
            "these pages must quote the number their guard holds today — follow the constant, or say " +
                "the rule without a number:\n  " + drifted.joinToString("\n  "),
            drifted.isEmpty(),
        )
    }

    /**
     * A doc that names a test names a test that exists: renaming a suite is common, and the doc that
     * still cites the old name reads as coverage that is not there. Gradle task names (`androidTest`)
     * are not classes and are listed here deliberately.
     */
    @Test
    fun everyTestClassADocNamesExists() {
        val classes = kotlinTypes()
        val gradleTasks = setOf("androidTest", "connectedDebugAndroidTest", "testDebugUnitTest")
        val missing = mutableListOf<String>()
        for (file in prose()) {
            file.readLines().forEachIndexed { i, line ->
                for (match in Regex("""`([A-Za-z0-9_]*Test[A-Za-z0-9_]*)`""").findAll(line)) {
                    val name = match.groupValues[1]
                    if (name in gradleTasks || name in classes) continue
                    missing += "${file.name}:${i + 1} -> `$name`"
                }
            }
        }
        assertTrue(
            "these docs name a test class the tree does not have — it was renamed or removed:\n  " +
                missing.joinToString("\n  "),
            missing.isEmpty(),
        )
    }

    /**
     * `docs/writing-docs.md` says a compatibility claim is evidenced, never asserted in adjectives.
     *
     * The evidential claim is what this project already makes (`xopp-bridge.md` states its contract and
     * names the tests), so the vague superlative is the drift: it reads as a stronger promise while
     * carrying no test behind it. `docs/releases/` is exempt — a changelog records what a release said,
     * and rewriting history is the opposite of an archive.
     */
    @Test
    fun compatibilityClaimsStayQualified() {
        val vague = listOf(
            "fully compatible",
            "100% compatible",
            "perfectly compatible",
            "completely lossless",
            "guaranteed lossless",
            "seamless conversion",
        )
        val found = mutableListOf<String>()
        for (file in prose().filter { it.parentFile?.name != "releases" }) {
            file.readLines().forEachIndexed { i, line ->
                val prose = line.replace(Regex("`[^`]*`"), " ").lowercase()
                vague.firstOrNull { it in prose }?.let {
                    found += "${file.name}:${i + 1} -> \"$it\" (name what was verified, or state the limitation)"
                }
            }
        }
        assertTrue(
            "these docs promise compatibility in adjectives instead of evidence — say which step was " +
                "verified and which was not (`docs/writing-docs.md`, *Two formats: state what survives*):\n  " +
                found.joinToString("\n  "),
            found.isEmpty(),
        )
    }

    /**
     * The writing standard is a document that must not quietly lose its own rules.
     *
     * `docs/writing-docs.md` is what every doc task follows, so its vocabulary, its phases and its
     * Definition of Done are read out of the file here: dropping a status word or a phase fails the
     * build, and so does a front door that stops pointing at it — a standard nobody links is a standard
     * nobody follows.
     */
    @Test
    fun theWritingStandardKeepsItsMandatoryParts() {
        val standard = File(repoRoot(), "docs/writing-docs.md")
        assertTrue("docs/writing-docs.md is missing — it is where a doc task's rules live", standard.isFile)
        val text = standard.readText()
        val vocabulary = listOf(
            "Supported", "Partially supported", "Experimental",
            "Planned", "Not supported", "Not verified",
        )
        val missingWords = vocabulary.filter { it !in text }
        assertTrue(
            "docs/writing-docs.md must keep the six status words every doc uses: $missingWords",
            missingWords.isEmpty(),
        )
        val missingPhases = (1..7).map { "Phase $it" }.filter { it !in text }
        assertTrue(
            "docs/writing-docs.md must keep its seven phases — a phase dropped is a step nobody runs: " +
                missingPhases,
            missingPhases.isEmpty(),
        )
        val audiences = listOf("New users", "Xournal++ users", "Regular users", "Developers", "Contributors")
        val missingAudiences = audiences.filter { it !in text }
        assertTrue(
            "docs/writing-docs.md must keep the audiences it writes for: $missingAudiences",
            missingAudiences.isEmpty(),
        )
        assertTrue(
            "docs/writing-docs.md must keep its Definition of Done",
            "Definition of Done" in text,
        )
        for (door in listOf("AGENTS.md", "README.md")) {
            assertTrue(
                "$door must point at docs/writing-docs.md: the standard is a step of a doc task only while " +
                    "both front doors send their reader to it",
                "docs/writing-docs.md" in File(repoRoot(), door).readText(),
            )
        }
    }

    /**
     * The merge engine runs on the `.mobix` open path, so no doc may call it dead code.
     *
     * `DocumentIo` merges a conflict sibling before the editor shows the document and records the
     * outcome as a notification; the surface for that notification does not exist yet, which is a gap
     * to state, not a reason to describe the engine as uncalled. The old sentences (`no caller`,
     * `nothing in the app calls it`) survived a rename precisely because they name no symbol.
     */
    @Test
    fun theMergeEngineIsNotDescribedAsDeadCode() {
        val bridge = File(repoRoot(), "docs/xopp-bridge.md").readText().replace(Regex("\\s+"), " ")
        assertTrue(
            "docs/xopp-bridge.md must state that the app calls `MobixMergeEngine` on the `.mobix` open path",
            "MobixMergeEngine" in bridge && "open path" in bridge,
        )
        val found = mutableListOf<String>()
        for (file in prose()) {
            file.readLines().forEachIndexed { i, line ->
                if ("merge" !in line.lowercase()) return@forEachIndexed
                val prose = line.replace(Regex("`[^`]*`"), " ").lowercase()
                if ("no caller" in prose || "nothing in the app calls" in prose) {
                    found += "${file.name}:${i + 1}"
                }
            }
        }
        assertTrue(
            "these sentences call the merge engine dead code, but the app calls it on the `.mobix` " +
                "open path (name the unsurfaced notification instead):\n  " + found.joinToString("\n  "),
            found.isEmpty(),
        )
    }

    /**
     * Data tables ship with their editor, so the `.mobix` capability table must not deny it.
     *
     * The row used to read *Model only — no editor exists* while `TableCellEditorDialog` was already
     * wired in the editor regions and another spoke described it; a reader scoping work from the
     * format's own honesty column would have rebuilt a feature that exists.
     */
    @Test
    fun theDataTableRowNamesTheEditorThatShips() {
        val doc = File(repoRoot(), "docs/mobix-format.md")
        val row = doc.readLines().firstOrNull { "| **Data tables**" in it }
        assertTrue("docs/mobix-format.md must keep its data-table capability row", row != null)
        assertTrue(
            "the data-table row must name the tool that ships, not 'no editor exists': $row",
            row!!.contains("**live**", ignoreCase = true) &&
                "the table tool places" in row && "no editor exists" !in row,
        )
    }

    /**
     * The front door names the one conversion the window refuses.
     *
     * A packaged `.xopp` whose background lives inside the package cannot be written back faithfully
     * by the window, which refuses it and leaves the file byte-identical. `Save As converts cleanly in
     * either direction` promised otherwise at the exact moment a user hands the app their file.
     */
    @Test
    fun theFrontDoorNamesTheConversionItRefuses() {
        val readme = File(repoRoot(), "README.md").readText()
        assertTrue(
            "README.md must name the packaged `.xopp` the Windows window refuses to rewrite",
            "packaged" in readme && "refuses" in readme,
        )
        assertTrue(
            "README.md must not promise conversion 'cleanly in either direction' — the window refuses " +
                "one case (docs/desktop-documents.md owns the refusal)",
            "converts cleanly in either direction" !in readme,
        )
    }

    /**
     * Typst is a preserved source, not a typesetter.
     *
     * `MathFlavor.TYPST` keeps and marks the source; every rendering path typesets through the LaTeX
     * parser and layout engine. Advertising `rendered as crisp vectors` bought a feature the build
     * does not have, and the failure surfaced after a user had typed their first formula.
     */
    @Test
    fun theTypstClaimStaysQualified() {
        val found = mutableListOf<String>()
        for (file in prose()) {
            file.readLines().forEachIndexed { i, line ->
                val lower = line.lowercase()
                if ("typst" in lower && ("crisp vector" in lower || "rendered as" in lower)) {
                    found += "${file.name}:${i + 1}"
                }
            }
        }
        assertTrue(
            "a Typst source is preserved and marked, not typeset: state the limitation instead of " +
                "promising rendered vectors:\n  " + found.joinToString("\n  "),
            found.isEmpty(),
        )
    }

    /**
     * The engine's advanced curves have a placement boundary, and the doc says so.
     *
     * Parametric and polar curves are drawn, exported and round-tripped, but `MultiFunctionPlotter`
     * places `y = f(x)` only — the reader who plans a UI for polar plots from the engine section needs
     * that sentence in the same place as the feature.
     */
    @Test
    fun thePlotPlacementBoundaryIsStated() {
        val text = File(repoRoot(), "docs/math-engine.md").readText()
        assertTrue(
            "docs/math-engine.md must state that the plot tool places Cartesian curves only — a polar " +
                "curve draws and exports, but cannot be created from it",
            "places Cartesian curves only" in text,
        )
    }

    /**
     * One page owns a capability's status, and the six words are that page's to spend.
     *
     * `writing-docs.md` defines them; `guide-limitations.md` is the only page that answers for a
     * capability with one. Everywhere else the rule is the rule for every other fact: link the owner
     * instead of restating its answer, because two answers drift apart and one of them ends up wrong.
     *
     * Only the **bold** spelling counts, and only under `docs/`. Bold is how the vocabulary is written,
     * so `UnsupportedOperationException`, the window's "Unsupported format" heading and a sentence whose
     * verb happens to be "supports" are not status claims. The front doors are out of scope as well:
     * `AGENTS.md` lists the words as a rule for writing, not as an answer about a feature.
     */
    @Test
    fun onlyTheStatusOwnerSpendsTheStatusWords() {
        val words = listOf(
            "Supported", "Partially supported", "Experimental", "Planned", "Not supported", "Not verified",
        ).sortedByDescending { it.length }
        val bold = Regex("""\*\*(${words.joinToString("|") { Regex.escape(it) }})\*\*""")
        val owners = setOf("writing-docs.md", "guide-limitations.md")
        val offenders = mutableListOf<String>()
        for (file in prose()) {
            if (file.parentFile.name != "docs" || file.name in owners) continue
            file.readLines().forEachIndexed { i, line ->
                bold.find(line)?.let { offenders += "${file.name}:${i + 1} — ${it.value}" }
            }
        }
        assertTrue(
            "a bold status word outside writing-docs.md and guide-limitations.md is a second matrix: " +
                "link the owner instead of answering for a capability:\n  " + offenders.joinToString("\n  "),
            offenders.isEmpty(),
        )
        val owner = File(repoRoot(), "docs/guide-limitations.md").readText()
        val absent = words.filter { it !in owner }
        assertTrue(
            "the status owner must spend all six words, or a reader cannot tell 'not there' from " +
                "'nobody wrote it down': " + absent.joinToString(", "),
            absent.isEmpty(),
        )
    }

    /** One forbidden sentence, and why it is forbidden. */
    private data class Claim(val text: String, val why: String, val onlyAbout: String? = null)

    /**
     * The titles `DesktopSettingSection` declares, in declaration order.
     *
     * Found by name under the window's source tree rather than by its old flat path: the window's code is
     * split into topic packages ([code-structure.md](code-structure.md)), and this guard is about what the doc
     * *says*, not about where the file sits.
     */
    private fun desktopSettingsEnum(): List<String> {
        val file = File(repoRoot(), "desktop/src/main/java/com/mobixournal/desktop")
            .walkTopDown()
            .firstOrNull { it.isFile && it.name == "SettingsSections.kt" }
            ?: return emptyList()
        val body = file.readText().substringAfter("enum class DesktopSettingSection")
        return Regex("""(?m)^\s{4}[A-Z_]+\(\s*\n\s*"([^"]+)"""")
            .findAll(body).map { it.groupValues[1] }.toList()
    }

    /** Every `class`/`object` name declared in a Kotlin source file of this checkout. */
    private fun kotlinTypes(): Set<String> {
        val names = mutableSetOf<String>()
        for (file in sources()) {
            for (line in file.readLines()) {
                Regex("""\b(?:class|object)\s+([A-Za-z0-9_]+)""").find(line)
                    ?.let { names += it.groupValues[1] }
            }
        }
        return names
    }

    /** The Kotlin sources under the repository root, build output excluded. */
    private fun sources(): List<File> {
        val root = repoRoot()
        val skipped = setOf(".git", "build", ".gradle", ".idea", "node_modules", ".kotlin")
        return root.walkTopDown()
            .onEnter { it == root || it.name !in skipped }
            .filter { it.isFile && it.extension == "kt" }
            .toList()
    }

    /**
     * Focus mode and overlay chrome docs stay pinned to the live constants and never leak internal
     * "Liquid Glass" terminology into user-facing guides.
     */
    @Test
    fun focusModeAndChromeDocsMatchLiveConstantsAndUserVocabulary() {
        val minSlots = com.mobixournal.ui.FOCUS_BAR_MIN_SLOTS
        val maxSlots = com.mobixournal.ui.FOCUS_BAR_MAX_SLOTS
        val chromeSettings = File(repoRoot(), "docs/chrome-settings.md").readText()
        assertTrue(
            "docs/chrome-settings.md must match FOCUS_BAR_MIN_SLOTS..FOCUS_BAR_MAX_SLOTS ($minSlots–$maxSlots slots)",
            "$minSlots–$maxSlots slots" in chromeSettings,
        )
        assertTrue(
            "docs/chrome-settings.md must not expose internal 'Liquid Glass' term in user-facing Focus mode copy",
            "Liquid Glass" !in chromeSettings,
        )
        val guideGestures = File(repoRoot(), "docs/guide-inking-and-gestures.md").readText()
        assertTrue(
            "docs/guide-inking-and-gestures.md must not expose internal 'Liquid Glass' term to users",
            "Liquid Glass" !in guideGestures,
        )
        val chromeDoc = File(repoRoot(), "docs/chrome.md").readText()
        assertTrue(
            "docs/chrome.md must describe the ChromeInsetsState.kt / setChromeInsets overlay mechanism",
            "ChromeInsetsState.kt" in chromeDoc && "setChromeInsets" in chromeDoc,
        )
    }

    /**
     * Keeps unimplemented roadmap features out of front doors (`README.md`, `site/index.html`) and
     * user guides (`docs/guide-*.md`): a capability is only advertised once its model exists in
     * `mobix-core/format/model`, and `Typst` stays out of headline feature lists while
     * `docs/guide-limitations.md` still records it as having no typesetter.
     */
    @Test
    fun unimplementedFeaturesStayOutOfFrontDoorsAndGuides() {
        val root = repoRoot()
        val modelText = File(root, "mobix-core/src/main/java/com/mobixournal/format/model")
            .listFiles { f -> f.isFile && f.extension == "kt" }
            .orEmpty()
            .joinToString("\n") { it.readText() }

        val gatedClaims = buildList {
            if ("MatrixElement" !in modelText) add("matrices" to "MatrixElement")
            if ("GeometryConstruction" !in modelText && "ConstrainedGeometry" !in modelText) {
                add("constrained geometry" to "GeometryConstruction")
            }
            if ("CodeBlockElement" !in modelText) {
                add("code block" to "CodeBlockElement")
                add("code blocks" to "CodeBlockElement")
            }
            if ("StudyCard" !in modelText) {
                add("flashcard" to "StudyCardElement")
                add("flashcards" to "StudyCardElement")
                add("study card" to "StudyCardElement")
                add("study cards" to "StudyCardElement")
                add("study deck" to "StudyCardElement")
                add("study decks" to "StudyCardElement")
            }
        }

        val guideFiles = File(root, "docs")
            .listFiles { f -> f.isFile && f.name.startsWith("guide-") && f.extension == "md" }
            .orEmpty()
            .sortedBy { it.name }
        val frontDoors = listOf(File(root, "README.md"), File(root, "site/index.html")).filter { it.isFile }
        val violations = mutableListOf<String>()

        for (file in frontDoors + guideFiles) {
            val content = file.readText()
            for ((phrase, modelClass) in gatedClaims) {
                if (Regex("""\b${Regex.escape(phrase)}\b""", RegexOption.IGNORE_CASE).containsMatchIn(content)) {
                    violations += "${file.name} advertises '$phrase' before $modelClass exists in mobix-core"
                }
            }
        }

        if ("MeasurementElement" !in modelText) {
            val measurementTargets = frontDoors + listOf(File(root, "docs/guide-stem-tools.md")).filter { it.isFile }
            for (file in measurementTargets) {
                if (Regex("""\bmeasurements\b""", RegexOption.IGNORE_CASE).containsMatchIn(file.readText())) {
                    violations += "${file.name} advertises 'measurements' before MeasurementElement exists in mobix-core"
                }
            }
        }

        val limitations = File(root, "docs/guide-limitations.md").readText()
        if ("no Typst typesetter" in limitations) {
            for (file in frontDoors) {
                if (Regex("""\bTypst\b""", RegexOption.IGNORE_CASE).containsMatchIn(file.readText())) {
                    violations += "${file.name} advertises 'Typst' while docs/guide-limitations.md records no Typst typesetter"
                }
            }
        }

        assertTrue(
            "unimplemented features advertised in front doors or user guides:\n  " +
                violations.joinToString("\n  "),
            violations.isEmpty(),
        )
    }

    /** The docs under the claim rules: every `.md` in `docs/` (releases frozen), plus the front doors. */
    private fun prose(): List<File> {
        val docs = File(repoRoot(), "docs").listFiles { f: File -> f.isFile && f.extension == "md" }!!
            .sortedBy { it.name }
        val front = listOf("README.md", "AGENTS.md").map { File(repoRoot(), it) }
        return (docs + front).filter { it.isFile }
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
