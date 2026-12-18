package com.mobixournal.guards

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `AGENTS.md` says this repo keeps documentation de-duplicated — each fact in one spoke, reachable
 * from the map — and that a stale doc should be caught mechanically rather than by discipline. The
 * architecture docs are exactly the place where that discipline had failed: a single
 * `docs/architecture.md` had grown to ~2500 lines, so the doc that "owns the internals" had to be
 * loaded whole and its topics were not addressable at all. It is now an index of one-topic spokes.
 *
 * This keeps that from happening again, in the two ways a doc set actually decays — it grows, and it
 * drifts. **Growth** (one file nobody can load, or two files claiming one topic):
 *
 *  - every spoke is reachable from the index, and every index row resolves;
 *  - every doc fits its **300-line** budget, which leaves headroom for the next sentence instead of a
 *    forced rewrite of the file before it;
 *  - every doc under `docs/` opens the same way (`# H1`, then a `> Read when …` line naming its reader)
 *    so a new one is written the way the rest are;
 *  - no two spokes share a title or a section heading — that is one topic with two homes, one of which
 *    is already going stale;
 *  - no sentence is pasted into two spokes: a moved paragraph leaves a pointer, not a copy;
 *  - **the front doors are documents too** (`README.md`, `AGENTS.md`). They sat outside `docs/`, so no
 *    rule looked at them, and the README grew three paragraphs of 12 000–23 000 characters, a desktop
 *    section retelling the spokes feature by feature, and a shortcut table `desktop-ui-layout.md`
 *    already owns. They now carry a recorded line budget, a cap on how long one paragraph of running
 *    prose may be ([noFrontDoorParagraphIsAWallOfText]), and the fact that a front door *points at*
 *    its spokes instead of restating them;
 *  - nothing at the repository root is an orphan: a file a reader meets first is named by a doc, a
 *    test or a script, or it does not belong there ([everyFileAtTheRootIsReferenced]).
 *
 * **Drift** (prose that describes code which has since changed):
 *
 *  - a code file a doc names must exist, so a rename, a move or a deletion fails here instead of
 *    confusing a reader who trusts the doc;
 *  - a doc named anywhere (`docs/…md`) must exist: `TODO.toml` used to send a reader to two spokes
 *    that had been split away, and only the files inside `docs/` were ever checked;
 *  - a task id a doc names must be in `TODO.toml` or `FINISHED.toml`;
 *  - every relative link and `#anchor` must resolve, so a renamed heading is caught at once.
 *
 * Not here, and deliberately: prose that is *wrong* in a way no file can witness ("the window is
 * read-only"). Those live in `DocClaimsTest`, next to the statements they protect.
 *
 * Unit tests run with the module directory (`app/`) as their working directory, so the repo root is
 * found by walking up; [repoRoot] fails loudly rather than passing vacuously if it is not there.
 */

/**
 * The doc page budget, in lines — the **one home** of the number.
 *
 * This class enforces it and `DocClaimsTest` reads it to check that every page which quotes the budget
 * still quotes *this* number, so a raised budget cannot leave three pages saying the old one.
 */
internal const val DOC_PAGE_LINE_BUDGET = 300

/** The line cap of a curated release note, in lines: `DocClaimsTest` reads it for the same reason. */
internal const val RELEASE_NOTE_LINES = 55

/** `README.md`'s word budget: enforced here, quoted by `docs/testing.md`, checked by `DocClaimsTest`. */
internal const val README_WORD_BUDGET = 1_400

/** `README.md`'s per-bullet character cap: one home, read by the claim guard as well as here. */
internal const val README_BULLET_CHAR_BUDGET = 300

/** The longest a paragraph of running prose may get in a front door, in characters. */
internal const val PROSE_PARAGRAPH_CHAR_BUDGET = 1_200

/** The longest a single line of a doc may get, in characters: one wall, one number. */
internal const val DOC_LINE_CHAR_BUDGET = 1_000

class DocsGuardTest {

    /**
     * A doc past this is a mono-doc: the point of a spoke is that one topic loads on its own, and the
     * number leaves a spoke room to grow into rather than starting its author with a rewrite.
     */
    private val lineBudget = DOC_PAGE_LINE_BUDGET

    /**
     * The index that has to reach every spoke. `docs/releases/` is exempt: those are the historical
     * changelogs, frozen at the version they describe and never linked from the index.
     */
    private val index = "architecture.md"

    /** A doc's opening contract: who should open it, in one line, so a new spoke is never a mystery. */
    private val readWhen = Regex("""^> Read (when|before)\b""")

    /**
     * Files a doc may name without one existing in this checkout: they live on a host (`/data/android`)
     * or are elided with `...`. Recorded here, not silently skipped.
     */
    private val hostOnlyScripts = setOf("emulator.sh", "adb-targets.sh")

    /**
     * The two files a reader meets before any spoke. They are not spokes: they point at the spokes,
     * which is why they get a budget of their own rather than an entry in the index.
     */
    private val frontDoors = listOf("README.md", "AGENTS.md")

    /**
     * How long a front door may be. Recorded rather than derived, like the source-size ceilings: the
     * numbers are what these two files cost after being cut back to their job, and a change that pushes
     * past one is a decision to state — usually by moving the paragraph to the spoke that owns it.
     *
     * `README.md` is the human's front door (what it is, how to run it, where to read more) and
     * `AGENTS.md` the agent's map; neither is a place to accumulate detail, because detail has an owner
     * in `docs/` and a second copy of it drifts. `AGENTS.md` carries the rule that makes
     * `docs/writing-docs.md` a step of every doc task, which is why its ceiling is the larger one.
     */
    private val frontDoorBudget = mapOf("README.md" to 160, "AGENTS.md" to 133)

    /**
     * The longest a single paragraph of **running prose** may get in a front door, in characters.
     *
     * A wall of text is not a style opinion here: the README's desktop section was one paragraph of
     * 13 369 characters describing every command the window has, and a paragraph that long has no
     * sentence a reader can find again.
     */
    private val proseParagraphWall = PROSE_PARAGRAPH_CHAR_BUDGET

    /**
     * Hard readability caps for `README.md` so it stays a scannable human overview rather than a
     * commit log or a dump of implementation micro-notes:
     * - [readmeMaxWords]: total words across `README.md` (prevents bypassing line caps with long lines).
     * - [readmeBulletWall]: max characters in a single bullet item (excluding markdown link targets),
     *   closing the loophole where 2 000-character essays were packed into `- **Feature**: ...` lines.
     */
    private val readmeMaxWords = README_WORD_BUDGET
    private val readmeBulletWall = README_BULLET_CHAR_BUDGET

    @Test
    fun everySpokeIsReachableFromTheIndex() {
        val indexText = docs.resolve(index).readText()
        val unreachable = spokes().filter { "(${it.name})" !in indexText }
        assertTrue(
            "these docs exist but the index never links them — add a row for each, or delete the " +
                "file: ${unreachable.map { it.name }}",
            unreachable.isEmpty(),
        )
    }

    @Test
    fun everyRelativeLinkResolvesToAFile() {
        val broken = mutableListOf<String>()
        for ((file, line, target) in links()) {
            val path = target.substringBefore('#')
            if (path.isEmpty() || path.startsWith("/") || "://" in path || path.startsWith("mailto:")) continue
            val resolved = File(file.parentFile, path).canonicalFile
            if (!resolved.exists()) broken += "${file.name}:$line -> $target"
        }
        assertTrue("these links point at nothing:\n  " + broken.joinToString("\n  "), broken.isEmpty())
    }

    @Test
    fun everyAnchorNamesAHeadingThatExists() {
        val broken = mutableListOf<String>()
        for ((file, line, target) in links()) {
            val anchor = target.substringAfter('#', "")
            if (anchor.isEmpty()) continue
            val path = target.substringBefore('#')
            val host = if (path.isEmpty()) file else File(file.parentFile, path)
            if (!host.isFile) continue
            val slugs = headings(host.readText()).map { slug(it) }
            if (anchor !in slugs) {
                broken += "${file.name}:$line -> $target (headings: ${slugs.joinToString(", ")})"
            }
        }
        assertTrue(
            "these anchors point at no heading — a heading was renamed and the link was not:\n  " +
                broken.joinToString("\n  "),
            broken.isEmpty(),
        )
    }

    @Test
    fun everyDocFitsTheLineBudget() {
        val fat = checkable().filter { it.readLines().size > lineBudget }
            .map { "${it.name} is ${it.readLines().size} lines" }
        assertTrue(
            "split these docs by topic (one spoke per topic, and add a row to the index):\n  " +
                fat.joinToString("\n  "),
            fat.isEmpty(),
        )
    }

    /**
     * A spoke opens with its title and says, in the next few lines, when to read it.
     *
     * This is the whole of the template — the rest of a spoke's shape is its own — and it is enforced
     * because a new doc written in a different shape is where a set of docs starts to come apart.
     */
    @Test
    fun everyDocOpensWithItsTitleAndAReadWhenLine() {
        val wrong = mutableListOf<String>()
        for (file in docsOfRecord()) {
            val lines = file.readLines()
            val title = lines.firstOrNull { it.isNotBlank() } ?: ""
            if (!title.startsWith("# ")) wrong += "${file.name}: does not open with an `# ` title"
            val opening = lines.take(20)
            if (opening.none { readWhen.containsMatchIn(it) }) {
                wrong += "${file.name}: no `> Read when …` line in its first 20 lines"
            }
        }
        assertTrue(
            "every doc under `docs/` opens the same way (`# Title`, then a `> Read when …` line that " +
                "names its reader — see `docs/writing-docs.md`):\n  " + wrong.joinToString("\n  "),
            wrong.isEmpty(),
        )
    }

    /**
     * A guide page ends where its reader can follow the rule: with the mechanism.
     *
     * The steps belong to the page; the reason behind them belongs to a spoke. So the last section is
     * `## How it works`, and it links at least one owner — a doc under `docs/` that is neither a guide
     * page nor the index. A page that closes on a list of its siblings is a page whose only description
     * of the rule is the guide, which is how a second home starts.
     *
     * `## How it works` is three words, so four task pages can share it: the heading collision rule only
     * guards a title or section long enough to be a topic (four words or more).
     */
    @Test
    fun everyGuidePageEndsByNamingTheMechanism() {
        val problems = mutableListOf<String>()
        for (page in guidePages()) {
            val lines = withoutCode(page.readText())
            val lastHeading = lines.indexOfLast { it.startsWith("## ") }
            if (lastHeading < 0 || lines[lastHeading].trim() != "## How it works") {
                val found = if (lastHeading < 0) "no section at all" else "\"${lines[lastHeading].trim()}\""
                problems += "${page.name}: its last section is $found, not \"## How it works\""
                continue
            }
            if (ownersOf(page).isEmpty()) {
                problems += "${page.name}: \"## How it works\" links no owning spoke"
            }
        }
        // An example is illustration, not structure: the guide index prints a skeleton that carries a
        // `## How it works` of its own, and reading that as the page's section is how a page whose own
        // closing heading had been swallowed still passed.
        val skeleton = "# Job\n\n```markdown\n## How it works\n\n[owner.md](owner.md)\n```\n"
        assertTrue(
            "a fenced example must not be read as the page's own sections: $skeleton",
            withoutCode(skeleton).none { it.startsWith("## ") },
        )
        assertTrue(
            "a guide page has to end by naming the spoke that owns the how, or the guide becomes the " +
                "only description of the rule:\n  " + problems.joinToString("\n  "),
            problems.isEmpty(),
        )
    }

    /**
     * A spoke a task page leans on names the page back.
     *
     * N3: the reader block ends with `For the task`, linking the page. One direction alone is how a guide
     * turns into the only description of a rule; the other is how a developer reading the mechanism finds
     * the page that has to change with it. So every owner a guide page links has to name that page in a
     * `For the task` line — the same line the page's closing section points at.
     */
    @Test
    fun everyOwnerNamesTheTaskPageThatLeansOnIt() {
        val missing = mutableListOf<String>()
        for (page in guidePages()) {
            for (owner in ownersOf(page)) {
                if (owner.readLines().none { "For the task" in it && page.name in it }) {
                    missing += "${owner.name} names no ${page.name} in a `For the task` line"
                }
            }
        }
        assertTrue(
            "a spoke a guide page leans on names it back at the end of its reader block, so the two " +
                "halves of one fact stay findable from either side:\n  " + missing.joinToString("\n  "),
            missing.isEmpty(),
        )
    }

    /**
     * The guide layer is for a **person doing a job**, so it has a shape of its own, and it is the shape
     * that keeps a task page a pointer rather than a second home. Three rules, all checkable:
     *
     *  - a **task line** in the opening lines, naming who the page is for and which platform it covers —
     *    the page a tablet reader opens must not be the one that describes the window;
     *  - an **owner link**: at least one relative link to a doc under `docs/` that is neither a guide
     *    page nor the index, so the mechanism behind the task has a home the page can point at instead
     *    of retelling it;
     *  - **registration** — the page is listed in the index above (or in the guide index once one
     *    exists), so no page is reachable only from another page's body.
     *
     * The layer is read at both of the shapes it has had: `docs/guide-*.md` today, `docs/guide/<page>.md`
     * after the folder move, so that move is a rename rather than a change to this rule.
     */
    @Test
    fun everyGuidePageCarriesItsTaskLineOwnerLinkAndRegistration() {
        val indexText = docs.resolve(index).readText()
        val guideIndex = listOf(File(docs, "guide-index.md"), File(docs.resolve("guide"), "index.md"))
            .firstOrNull { it.isFile }
        val missing = mutableListOf<String>()
        for (page in guidePages()) {
            val opening = page.readLines().take(12)
            val taskLine = opening.firstOrNull { it.startsWith("_A guide page for ") && it.endsWith("_") }
            if (taskLine == null) {
                missing += "${page.name}: no `_A guide page for …_` line in its opening"
            } else {
                val audience = taskLine.removePrefix("_A guide page for ").substringBefore(':')
                if (':' !in taskLine) {
                    missing += "${page.name}: its task line does not state the job after a colon"
                } else if (!Regex("Android|Windows").containsMatchIn(audience)) {
                    missing += "${page.name}: its task line names no platform (Android, Windows)"
                }
                if (!taskLine.contains("[architecture.md](architecture.md)")) {
                    missing += "${page.name}: its task line lost the link back to the index"
                }
            }
            if (ownersOf(page).isEmpty()) {
                missing += "${page.name}: links no owner — a guide page points at the spoke that owns the how"
            }
            val registered = page.name in indexText ||
                page.relativeTo(docs).invariantSeparatorsPath in indexText ||
                guideIndex?.readText()?.contains(page.name) == true
            if (!registered) missing += "${page.name}: not registered in ${guideIndex?.name ?: index}"
        }
        assertTrue(
            "the guide layer's three rules (task line, owner link, registration) are what keep a user " +
                "page a pointer rather than a second home:\n  " + missing.joinToString("\n  "),
            missing.isEmpty(),
        )
    }

    /**
     * The pages the process promises exist, whatever the guards say about their contents.
     *
     * Governance is worth writing down only while the pages it names are there. A missing contributor
     * entry point, review checklist or release index is not a broken link — nothing points at a file
     * that was deleted — so every check above stays green while the promise itself is gone.
     */
    @Test
    fun thePagesTheProcessPromisesExist() {
        val promised = listOf(
            "README.md", "AGENTS.md", "CONTRIBUTING.md",
            ".github/PULL_REQUEST_TEMPLATE.md", ".github/workflows/build.yml",
            "docs/architecture.md", "docs/writing-docs.md", "docs/doc-governance.md",
            "docs/guide-index.md", "docs/guide-limitations.md", "docs/guide-troubleshooting.md",
            "docs/releases/index.md",
        )
        val missing = promised.filter { !File(repoRoot(), it).isFile }
        assertTrue(
            "these pages carry the process (`docs/doc-governance.md`) and none may disappear quietly: $missing",
            missing.isEmpty(),
        )
    }

    /**
     * A release note nobody lists is a version nobody can find.
     *
     * The notes are written by the release command, so the index is the only thing that has to remember
     * them: a note added without its row is reachable from a GitHub release and from nowhere else.
     */
    @Test
    fun everyReleaseNoteIsListedInTheIndex() {
        val folder = File(docs, "releases")
        val indexText = File(folder, "index.md").readText()
        val notes = folder.listFiles { f: File -> f.isFile && f.extension == "md" && f.name != "index.md" }
            .orEmpty().map { it.name }.sorted()
        val unlisted = notes.filter { it !in indexText }
        assertTrue("docs/releases/ must hold at least one note to index", notes.isNotEmpty())
        assertTrue(
            "every note in docs/releases/ has a row in its index, or the version is unreachable from the " +
                "page that lists them: $unlisted",
            unlisted.isEmpty(),
        )
    }

    /**
     * Release notes from v2.6.0 onward must be curated into compact thematic highlights (at most
     * [RELEASE_NOTE_LINES] lines, no raw draft comment, with a `## Downloads` table and a
     * `**Full diff**:` link).
     */
    @Test
    fun modernReleaseNotesStayCompactAndCurated() {
        val folder = File(docs, "releases")
        val versionRegex = Regex("""^v(\d+)\.(\d+)\.(\d+)\.md$""")
        val violations = mutableListOf<String>()
        for (file in folder.listFiles { f: File -> f.isFile && f.extension == "md" }.orEmpty()) {
            val match = versionRegex.matchEntire(file.name) ?: continue
            val (maj, min, pat) = match.destructured
            val key = maj.toInt() * 1_000_000 + min.toInt() * 1_000 + pat.toInt()
            if (key < 2_006_000) continue
            val text = file.readText()
            val lines = text.lines()
            if (lines.size > RELEASE_NOTE_LINES) {
                violations += "${file.name} has ${lines.size} lines (max $RELEASE_NOTE_LINES)"
            }
            if ("<!-- Draft generated from FINISHED.toml" in text) {
                violations += "${file.name} still contains the raw draft comment"
            }
            if ("## Downloads" !in text) {
                violations += "${file.name} is missing `## Downloads`"
            }
            if ("**Full diff**:" !in text) {
                violations += "${file.name} is missing `**Full diff**:`"
            }
        }
        assertTrue(
            "curated release notes must stay compact (<=$RELEASE_NOTE_LINES lines, no draft marker, " +
                "Downloads + Full diff):\n" +
                violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }

    /**
     * The build names its modules, and two pages have to agree with it.
     *
     * A module is a fact the build owns: `settings.gradle.kts` includes it, its directory exists, and
     * [repo-layout.md] is the page that says what lives where. Reading the three together is what catches
     * a module added without its paragraph and a paragraph whose module was removed.
     */
    @Test
    fun everyGradleModuleIsBuiltAndInTheLayoutPage() {
        val root = repoRoot()
        val included = Regex("""include\(\s*":([A-Za-z0-9._-]+)"\s*\)""")
            .findAll(File(root, "settings.gradle.kts").readText())
            .map { it.groupValues[1] }.toSet()
        val absent = included.filter { !File(root, it).isDirectory }
        assertTrue("settings.gradle.kts must include the modules this test reads", included.isNotEmpty())
        val layout = File(docs, "repo-layout.md").readText()
        val unnamed = included.filter { "`$it/`" !in layout }
        val unbuilt = root.listFiles().orEmpty()
            .filter { it.isDirectory && File(it, "build.gradle.kts").isFile }
            .map { it.name }.toSet() - included
        assertTrue(
            "the build and the docs have to name the same modules: a module `settings.gradle.kts` includes " +
                "must exist and appear in `docs/repo-layout.md`, and a module with a `build.gradle.kts` must " +
                "be included\n  no such directory: $absent\n  not in repo-layout.md: $unnamed\n" +
                "  not in settings.gradle.kts: $unbuilt",
            absent.isEmpty() && unnamed.isEmpty() && unbuilt.isEmpty(),
        )
    }

    /**
     * The version the build carries is the version the docs describe.
     *
     * Two artifacts, two numbers (`versionName` in `app/build.gradle.kts`, `packageVersion` in
     * `desktop/build.gradle.kts`), and three pages that quote them for a reader: the release index, the
     * status page and the version's own note. Nothing rebuilt them together, so a release could ship
     * while the page a user checks first still described the previous one.
     */
    @Test
    fun theVersionsTheDocsNameAreTheBuiltOnes() {
        val root = repoRoot()
        val app = File(root, "app/build.gradle.kts").readText()
        val android = Regex("""versionName\s*=\s*"([^"]+)""").find(app)?.groupValues?.get(1)
        val code = Regex("""versionCode\s*=\s*(\d+)""").find(app)?.groupValues?.get(1)
        val desktop = Regex("""packageVersion\s*=\s*"([^"]+)""")
            .find(File(root, "desktop/build.gradle.kts").readText())?.groupValues?.get(1)
        assertTrue(
            "both version lines must be readable from the build files (app versionName, desktop packageVersion)",
            android != null && desktop != null,
        )
        val index = File(docs, "releases/index.md").readText()
        val matrix = File(docs, "guide-limitations.md").readText()
        val wrong = mutableListOf<String>()
        if (android != null && android !in index) wrong += "Android $android is missing from the release index"
        if (android != null && android !in matrix) wrong += "Android $android is missing from the status page"
        if (desktop != null && desktop !in index) wrong += "Desktop $desktop is missing from the release index"
        if (desktop != null && desktop !in matrix) wrong += "Desktop $desktop is missing from the status page"
        if (android != null) {
            val note = File(root, "docs/releases/v$android.md")
            if (!note.isFile) wrong += "there is no release note for Android $android"
            else if (code != null && "versionCode $code" !in note.readText()) {
                wrong += "the $android note does not name versionCode $code"
            }
        }
        // The guide pages carry the same pair in one sentence each. A release that moved only the
        // three pages above left eleven of them describing the previous build, and nothing said so:
        // 2.3.0 needed every one of these lines edited by hand.
        val truth = Regex("""This page is true for Android \*\*([^*]+)\*\* and desktop \*\*([^*]+)\*\*""")
        val guides = docs.listFiles { file -> file.isFile && file.name.startsWith("guide-") }
            .orEmpty().sortedBy { it.name }
        guides.forEach { page ->
            val match = truth.find(page.readText()) ?: return@forEach
            if (match.groupValues[1] != android || match.groupValues[2] != desktop) {
                wrong += "${page.name} says ${match.groupValues[1]} and ${match.groupValues[2]}"
            }
        }
        assertTrue(
            "the guide pages must carry the sentence this check reads, or the version they claim is " +
                "uncovered: found it on ${guides.count { truth.containsMatchIn(it.readText()) }}",
            guides.count { truth.containsMatchIn(it.readText()) } >= 8,
        )
        val installAndroid = File(docs, "guide-install-android.md").readText()
        if (android != null && "**$android**" !in installAndroid) {
            wrong += "guide-install-android.md does not name $android"
        }
        if (code != null && "versionCode $code" !in installAndroid) {
            wrong += "guide-install-android.md does not name versionCode $code"
        }
        if (desktop != null && "**$desktop**" !in File(docs, "guide-install-windows.md").readText()) {
            wrong += "guide-install-windows.md does not name $desktop"
        }
        val readout = Regex("""`Version`\s*→\s*\*([^*]+)\*""")
            .find(File(docs, "desktop-settings.md").readText())
            ?.groupValues?.get(1)
        if (readout != desktop) {
            wrong += "desktop-settings.md shows Version $readout, not $desktop"
        }
        assertTrue(
            "a version the build carries is the version the docs describe, or the page a user checks " +
                "first describes the previous release: $wrong",
            wrong.isEmpty(),
        )
    }

    /**
     * The layout page's package list is a map, and every entry on it has to point somewhere.
     *
     * `repo-layout.md` named a package as `app/src/main/java/com/mobixournal/app/src/main/java/...` — a
     * paste that resolves nowhere — and no check failed, because a path in a code span is prose to the
     * link test. The base package was missing from the same list for as long as nobody re-read it.
     */
    @Test
    fun everyPackageTheLayoutPageNamesExists() {
        val named = Regex("""`((?:app|mobix-core|desktop)/[^`]+)`""")
            .findAll(File(docs, "repo-layout.md").readText())
            .map { it.groupValues[1] }.toSet()
        val missing = named.filter { !File(repoRoot(), it).isDirectory }.sorted()
        val unlisted = mutableListOf<String>()
        for (module in listOf("app", "mobix-core", "desktop")) {
            val base = File(repoRoot(), "$module/src/main/java/com/mobixournal")
            if (!base.isDirectory) continue
            base.walkTopDown()
                .filter { dir -> dir.isDirectory && dir.listFiles().orEmpty().any { it.extension == "kt" } }
                .forEach { dir ->
                    val path = dir.relativeTo(repoRoot()).invariantSeparatorsPath
                    if (path !in named) unlisted += path
                }
        }
        assertTrue("the layout page must list packages for this check to read", named.size >= 20)
        assertTrue(
            "docs/repo-layout.md is the map of the packages: an entry that is not a directory sends a " +
                "reader nowhere, and a package holding Kotlin that no entry names is invisible in it\n" +
                "  not a directory: $missing\n  not listed: ${unlisted.sorted()}",
            missing.isEmpty() && unlisted.isEmpty(),
        )
    }

    /**
     * The capability matrix keeps its own shape: one capability, two shells, one of the six words.
     *
     * The status words belong to one page, but nothing yet stopped that page from growing a cell in
     * prose — "works mostly", "fine on Windows" — which is how a matrix quietly becomes an essay, and a
     * reader loses the one place they could compare two cells.
     */
    @Test
    fun everyMatrixRowSpendsAnOfficialWord() {
        val matrix = File(docs, "guide-limitations.md").readText()
            .substringAfter("## The matrix")
            .substringBefore("\n## ")
        val words = setOf(
            "Supported", "Partially supported", "Experimental", "Planned", "Not supported",
            "Not verified", "—",
        )
        val wrong = mutableListOf<String>()
        var checked = 0
        for (line in matrix.lines()) {
            if (!line.trimStart().startsWith("|")) continue
            val cells = line.trim().trim('|').split('|').map { it.trim() }
            if (cells.size < 5) {
                wrong += "a row has ${cells.size} cells instead of 5: $line"
                continue
            }
            if (cells[0] == "Capability" || cells[1].startsWith("---")) continue
            checked++
            for ((shell, cell) in listOf("Android" to cells[1], "Windows" to cells[2])) {
                val word = cell.removeSurrounding("**")
                if (word !in words) wrong += "`${cells[0]}` on $shell says `$word`"
            }
            if ("](" !in cells[4]) wrong += "`${cells[0]}` has no evidence link"
        }
        assertTrue("the matrix section must carry rows to check, or this test reads nothing", checked >= 5)
        assertTrue(
            "a matrix row spends one of the six words per shell (or —) and links its evidence, so the page " +
                "stays comparable rather than becoming prose: $wrong",
            wrong.isEmpty(),
        )
    }

    /**
     * An image is a claim about the UI, so both directions of it are checked: every picture a page shows
     * is a file that exists, and no capture sits under `docs/assets/` that no page shows any more.
     *
     * The link test already resolves `src="…"`, which is how the README writes its gallery, so a missing
     * screenshot fails there. What nothing saw was the other half — a capture replaced by a better one and
     * its predecessor left behind, or a page deleted while its image stayed. A small public asset folder
     * has no room for a picture nothing claims.
     */
    @Test
    fun everyImageAssetIsShownAndEveryShownImageExists() {
        val assets = File(repoRoot(), "docs/assets")
        assertTrue("docs/assets/ holds the images the front door shows", assets.isDirectory)
        val files = assets.listFiles().orEmpty().filter { it.isFile }
        assertTrue("docs/assets/ must hold the images the pages show", files.isNotEmpty())
        val shown = prose().filter { it.isFile }.joinToString("\n") { it.readText() }
        val unused = files.map { it.name }.filter { it !in shown }.sorted()
        assertTrue(
            "an image under docs/assets/ that no page shows is a picture the documentation has stopped " +
                "claiming — reference it from a page, or delete it: $unused",
            unused.isEmpty(),
        )
    }

    /**
     * The README tells a reader which file to download, and the scripts that build the releases name the
     * same files.
     *
     * An artefact renamed in a script leaves the install step pointing at a file the release does not
     * carry, and nothing failed before this: a file name in prose is only prose. Both names are read out of
     * the scripts that produce them, so the comparison needs no build, no device and no network.
     */
    @Test
    fun theReadmeNamesTheArtefactsTheScriptsBuild() {
        val root = repoRoot()
        val readme = File(root, "README.md").readText()
        val signedApk = File(root, "scripts/release-apk.sh").readLines()
            .firstOrNull { it.startsWith("SIGNED=\"") }
            ?.substringAfter('"')?.substringBefore('"')?.substringAfterLast('/')
            // The published name carries the app's version, as the MSI's does: `MobiXournal-<version>.apk`.
            ?.replace(Regex("""\$\{?VERSION\}?"""), "<version>")
        val setupNaming = File(root, "scripts/desktop-package.ps1").readLines()
            .firstOrNull { "\"MobiXournal-" in it && "-setup.exe\"" in it }
        val portableNaming = File(root, "scripts/desktop-package.ps1").readLines()
            .firstOrNull { "\"MobiXournal-" in it && "-portable.zip\"" in it }
        assertTrue("scripts/release-apk.sh must name the APK it signs", signedApk != null)
        assertTrue("scripts/desktop-package.ps1 must name the setup it links", setupNaming != null)
        assertTrue("scripts/desktop-package.ps1 must name the portable zip it writes", portableNaming != null)
        val wrong = mutableListOf<String>()
        if (signedApk != null && "`$signedApk`" !in readme) {
            wrong += "the README never names `$signedApk`, the file `scripts/release-apk.sh` signs"
        }
        if (setupNaming != null && "MobiXournal-<version>-setup.exe" !in readme) {
            wrong += "the README never names `MobiXournal-<version>-setup.exe`, the pattern " +
                "`scripts/desktop-package.ps1` links"
        }
        if (portableNaming != null && "MobiXournal-<version>-portable.zip" !in readme) {
            wrong += "the README never names `MobiXournal-<version>-portable.zip`, the portable folder " +
                "`scripts/desktop-package.ps1` zips"
        }
        assertTrue(
            "the install steps must name the artefacts the release scripts build, or a reader goes " +
                "looking for a file that is not published: $wrong",
            wrong.isEmpty(),
        )
    }

    /**
     * Every doc a reader can open directly under `docs/` — spokes, the index, the tooling pair and the
     * writing standard. `docs/releases/` is exempt: a changelog is frozen at the version it describes.
     */
    private fun docsOfRecord(): List<File> =
        docs.listFiles { f: File -> f.isFile && f.extension == "md" }!!.sortedBy { it.name }

    /**
     * One topic, one home: no two spokes may carry the same H1, and no section heading of four words or
     * more may appear in two of them. A short heading (`Decisions`, `How it is tested`) is a shape rather
     * than a topic and is allowed twice; a long one is a subject, and a subject with two homes drifts.
     */
    @Test
    fun noTwoSpokesShareATitleOrASection() {
        val titles = mutableMapOf<String, MutableSet<String>>()
        val sections = mutableMapOf<String, MutableSet<String>>()
        for (file in spokes()) {
            var fenced = false
            for (raw in file.readLines()) {
                if (raw.trimStart().startsWith("```")) fenced = !fenced
                if (fenced) continue
                val match = Regex("""^(#{1,6})\s+(.*)$""").find(raw) ?: continue
                val level = match.groupValues[1].length
                val text = match.groupValues[2].trim().lowercase()
                if (level == 1) titles.getOrPut(text) { mutableSetOf() } += file.name
                if (text.split(Regex("""\s+""")).size >= 4) {
                    sections.getOrPut(text) { mutableSetOf() } += file.name
                }
            }
        }
        val clashTitles = titles.filterValues { it.size > 1 }
        val clashSections = sections.filterValues { it.size > 1 }
        assertTrue(
            "two spokes claim one title — a topic has one home:\n  " +
                clashTitles.entries.joinToString("\n  ") { "${it.key} in ${it.value}" },
            clashTitles.isEmpty(),
        )
        assertTrue(
            "two spokes claim one section heading — keep it in one and link from the other:\n  " +
                clashSections.entries.joinToString("\n  ") { "${it.key} in ${it.value}" },
            clashSections.isEmpty(),
        )
    }

    /**
     * A paragraph that moved leaves a pointer, not a copy: pasting it into the new spoke too is how the
     * two copies start to disagree. Twelve words is long enough that a match is a moved sentence rather
     * than a phrase both docs legitimately use.
     */
    @Test
    fun noSentenceIsPastedIntoTwoDocs() {
        val seen = mutableMapOf<String, MutableSet<String>>()
        for (file in prose()) {
            var fenced = false
            for (raw in file.readLines()) {
                val trimmed = raw.trim()
                if (trimmed.startsWith("```")) fenced = !fenced
                if (fenced) continue
                if (trimmed.isEmpty() || trimmed.startsWith(">") || trimmed.startsWith("|")) continue
                if (trimmed.startsWith("#") || trimmed.startsWith("_One spoke")) continue
                for (sentence in trimmed.split(Regex("""(?<=[.!?])\s+"""))) {
                    val normal = sentence.lowercase()
                        .replace(Regex("""[^\p{L}\p{N} ]"""), "")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                    if (normal.split(' ').size < 12) continue
                    seen.getOrPut(normal) { mutableSetOf() } += file.name
                }
            }
        }
        val pasted = seen.filterValues { it.size > 1 }
        assertTrue(
            "the same sentence appears in more than one doc — move it to its owner and link:\n  " +
                pasted.entries.joinToString("\n  ") { "${it.value} :: ${it.key.take(90)}…" },
            pasted.isEmpty(),
        )
    }

    /**
     * A doc that names a code file names a file that **exists**.
     *
     * Prose cannot be compiled, so a renamed or deleted file leaves the doc describing a class nobody
     * can open — the most common way these docs go stale, and invisible to every other check. Only
     * tokens that are clearly a path with a code extension are read (`render/InkGeometry.kt`,
     * `scripts/build.sh`); host-only scripts and `...`-elided paths are listed above.
     */
    @Test
    fun everyCodeFileADocNamesExists() {
        val paths = repoFiles()
        val named = Regex("""`([A-Za-z0-9_./-]+\.(?:kt|kts|sh|py|toml))`""")
        val missing = mutableListOf<String>()
        for (file in prose()) {
            file.readLines().forEachIndexed { i, raw ->
                for (match in named.findAll(raw)) {
                    val token = match.groupValues[1]
                    if (token.startsWith("/") || "..." in token) continue
                    if (token in hostOnlyScripts) continue
                    val found = paths.any { it == token || it.endsWith("/$token") }
                    if (!found) missing += "${file.name}:${i + 1} -> `$token`"
                }
            }
        }
        assertTrue(
            "these docs name a code file that is not in the tree — it was renamed, moved or deleted:\n  " +
                missing.joinToString("\n  "),
            missing.isEmpty(),
        )
    }

    /**
     * The slug is the guard for anchors, so it is guarded: it has to match the strings the docs
     * actually write, including the em dash (dropped, like GitHub does) and an explicit `{#…}`.
     */
    @Test
    fun theSlugMatchesHowAnchorsAreWritten() {
        assertEquals("stylus--selection-roadmap", slug("Stylus & selection roadmap"))
        assertEquals("the-xopp-format-code-derived--this-is-its-authoritative-home", slug("The `.xopp` format (code-derived \u2014 this is its authoritative home)"))
        assertEquals("fidelity-notes--round-trip-hazards", slug("Fidelity notes / round-trip hazards"))
        assertEquals("selecting-objects-render", slug("Selecting objects (`render/`)"))
        assertEquals("relative-pdf-references", slug("Relative PDF references {#relative-pdf-references}"))
    }

    /**
     * A doc that names a task names a task that **exists**.
     *
     * The spoke docs are where a fact's owner and its unfinished work are recorded together — the native
     * format's capability table marks a row "live only where the open/save path actually runs it, and
     * otherwise names the task that will make it live" — so an id that has since been archived, renamed
     * or never added reads as pending work that is not there. That is a drift no reader can see: the doc
     * is prose and the id is a string in another file. This is the something that catches it.
     */
    @Test
    fun everyTaskIdADocNamesExists() {
        val ids = taskIds()
        val unknown = mutableListOf<String>()
        for (file in checkable()) {
            file.readLines().forEachIndexed { i, raw ->
                for (match in taskIdLike.findAll(raw)) {
                    val slug = match.groupValues[1]
                    if (slug in ids || slug in proseThatLooksLikeATaskId) continue
                    unknown += "${file.name}:${i + 1} -> `$slug`"
                }
            }
        }
        assertTrue(
            "these read as task ids but no task has them — fix the reference, or add the phrase to " +
                "proseThatLooksLikeATaskId deliberately:\n  " + unknown.joinToString("\n  "),
            unknown.isEmpty(),
        )
    }

    /**
     * A doc that names another doc names one that **exists**.
     *
     * The architecture spokes are joined by name — `TODO.toml`'s scopes tell a task to read and update
     * `docs/<topic>.md`, and the map in `AGENTS.md` is a list of them — so a spoke that was split, renamed
     * or dropped leaves a task that sends its reader to a file nobody can open. That is invisible to the
     * link check, which only looked at the files inside `docs/`.
     *
     * `FINISHED.toml` is deliberately **not** read: it is the finished-work archive, and a description
     * there records what a task said when it was picked up. A doc it named may legitimately have been
     * split since; rewriting history to match is the opposite of an archive.
     */
    @Test
    fun everyDocADocNamesExists() {
        val missing = mutableListOf<String>()
        for (file in prose() + listOf(File(repoRoot(), "TODO.toml"))) {
            file.readLines().forEachIndexed { i, line ->
                for (match in docReference.findAll(line)) {
                    val target = "docs/" + match.groupValues[1]
                    // A *template* is not a path: `docs/releases/vX.Y.Z.md` names whichever version is
                    // being cut, and `<topic>`/`...` are the shapes an instruction uses.
                    if (elided.containsMatchIn(target)) continue
                    if (!File(repoRoot(), target).isFile) missing += "${file.name}:${i + 1} -> $target"
                }
            }
        }
        assertTrue(
            "these references name a doc the tree does not have — fix the reference, or add the spoke " +
                "(see 'Adding a spoke' in docs/architecture.md):\n  " + missing.joinToString("\n  "),
            missing.isEmpty(),
        )
    }

    /**
     * The front doors keep their **size**, in lines and in how long one paragraph may run.
     *
     * `everyDocFitsTheLineBudget` never saw them, and a front door with no ceiling is where detail
     * accumulates: the README reached 539 lines and one 23 000-character block of nested bullets. The
     * budget is a ratchet — the numbers are what the files cost once cut back to their job, so the next
     * paragraph has to be argued for, and the argument is usually "this belongs to a spoke".
     */
    @Test
    fun eachFrontDoorFitsItsBudget() {
        val fat = frontDoorBudget.mapNotNull { (name, budget) ->
            val file = File(repoRoot(), name)
            if (!file.isFile) return@mapNotNull null
            val lines = file.readLines().size
            if (lines > budget) "$name is $lines lines (budget $budget)" else null
        }
        assertTrue(
            "these front doors grew past the size they are meant to hold — move the detail to the spoke " +
                "that owns it and link, or raise the number in `frontDoorBudget` as a decision:\n  " +
                fat.joinToString("\n  "),
            fat.isEmpty(),
        )
    }

    /**
     * A paragraph of running prose in a front door stays short enough to read.
     *
     * Long is not the problem — *unbroken* is: a paragraph of 13 000 characters has no sentence a reader
     * can come back to, and the README's desktop section was exactly one of those. Splitting it costs a
     * blank line and a full stop, which is the whole of the remedy this check asks for. Lists, tables,
     * quotes, headings, HTML and fenced code are exempt ([proseParagraphs] is what decides).
     */
    @Test
    fun noFrontDoorParagraphIsAWallOfText() {
        val walls = mutableListOf<String>()
        for (name in frontDoors) {
            val file = File(repoRoot(), name)
            if (!file.isFile) continue
            for ((start, end, chars) in proseParagraphs(file)) {
                if (chars > proseParagraphWall) {
                    walls += "$name:$start-$end is $chars characters (max $proseParagraphWall) — break it " +
                        "into paragraphs, or move the detail to its spoke"
                }
            }
        }
        assertTrue("these paragraphs are walls of text:\n  " + walls.joinToString("\n  "), walls.isEmpty())
    }

    /**
     * User-facing task pages stay short and scannable: at most 120 lines per guide and no prose
     * paragraph over 500 characters, so guides remain step-by-step instructions rather than essays.
     */
    @Test
    fun everyGuidePageStaysConcise() {
        val maxGuideLines = 120
        val maxGuideParagraphChars = 500
        val violations = mutableListOf<String>()
        for (page in guidePages()) {
            val lineCount = page.readLines().size
            if (lineCount > maxGuideLines) {
                violations += "${page.name} is $lineCount lines (max $maxGuideLines) — split or trim it"
            }
            for ((start, end, chars) in proseParagraphs(page)) {
                if (chars > maxGuideParagraphChars) {
                    violations += "${page.name}:$start-$end is $chars chars (max $maxGuideParagraphChars)"
                }
            }
        }
        assertTrue("user guides must stay concise:\n  " + violations.joinToString("\n  "), violations.isEmpty())
    }

    /**
     * Technical spokes must not pack 1,000+ character essays onto a single unwrapped line; break
     * dense sections into short paragraphs or bullet lists.
     */
    @Test
    fun noSpokeLineIsAWallOfText() {
        val maxLineChars = DOC_LINE_CHAR_BUDGET
        val walls = mutableListOf<String>()
        for (file in spokes()) {
            var fenced = false
            file.readLines().forEachIndexed { idx, raw ->
                val trimmed = raw.trim()
                if (trimmed.startsWith("```")) {
                    fenced = !fenced
                    return@forEachIndexed
                }
                if (fenced || trimmed.startsWith("|") || trimmed.startsWith("#") || trimmed.startsWith(">")) {
                    return@forEachIndexed
                }
                if (raw.length > maxLineChars) {
                    walls += "${file.name}:${idx + 1} is ${raw.length} chars (max $maxLineChars)"
                }
            }
        }
        assertTrue("these doc lines are walls of text:\n  " + walls.joinToString("\n  "), walls.isEmpty())
    }

    /**
     * Plain-text diagram fences (` ```text `) must not trap Markdown prose, bold runs, or `.md` links,
     * which render literally instead of formatting.
     */
    @Test
    fun noTextCodeFenceContainsMarkdownProse() {
        val linkRe = Regex("""\[[^\]]+]\([^)]+\.md[^)]*\)""")
        val hits = mutableListOf<String>()
        for (file in spokes()) {
            var inTextFence = false
            file.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trimStart()
                if (trimmed.startsWith("```text")) {
                    inTextFence = true
                } else if (trimmed.startsWith("```")) {
                    inTextFence = false
                } else if (inTextFence && (linkRe.containsMatchIn(line) || "**" in line)) {
                    hits += "${file.name}:${idx + 1}"
                }
            }
        }
        assertTrue(
            "Markdown prose/links found inside ```text code fences:\n  " + hits.joinToString("\n  "),
            hits.isEmpty(),
        )
    }

    /**
     * Architecture spokes use objective, verifiable specifications rather than subjective design-manifesto
     * adjectives or transition slogans.
     */
    @Test
    fun noSpokeUsesManifestoAdjectives() {
        val banned = Regex("""\b(sleek|luminescent|vibrant|chunky|bulky)\b|moving beyond heavy""", RegexOption.IGNORE_CASE)
        val hits = mutableListOf<String>()
        for (file in spokes()) {
            var fenced = false
            file.readLines().forEachIndexed { idx, line ->
                if (line.trimStart().startsWith("```")) fenced = !fenced
                if (!fenced) {
                    val m = banned.find(line)
                    if (m != null) hits += "${file.name}:${idx + 1} ('${m.value}')"
                }
            }
        }
        assertTrue(
            "Subjective manifesto wording found in docs/ spokes:\n  " + hits.joinToString("\n  "),
            hits.isEmpty(),
        )
    }

    /**
     * `README.md` must stay scannable and readable for a human (`AGENTS.md`).
     *
     * Previously, updates bypassed [noFrontDoorParagraphIsAWallOfText] by cramming 1 500–2 200 characters
     * of commit-log notes, `dp` measurements and internal constants into single `- **Bullet**: ...` lines
     * until `README.md` reached 68 KB (~10 800 words). This test enforces:
     * 1. Total word count stays within [readmeMaxWords].
     * 2. Every bullet line stays within [readmeBulletWall] visible characters (link URLs stripped).
     * 3. No Kotlin `.kt` file names, raw `dp` measurements, or historical changelog phrases ("used to be",
     *    "previously", "still in the code") appear in `README.md` — those belong in `docs/` or `FINISHED.toml`.
     */
    @Test
    fun readmeStaysReadableForAHuman() {
        val readme = File(repoRoot(), "README.md")
        assertTrue("README.md is missing", readme.isFile)
        val text = readme.readText()
        val words = text.split(Regex("""\s+""")).count { it.isNotBlank() }
        assertTrue(
            "README.md is $words words (max $readmeMaxWords) — keep README.md concise and move detail to docs/",
            words <= readmeMaxWords,
        )

        val violations = mutableListOf<String>()
        var fenced = false
        val linkTarget = Regex("""]\([^)]*\)""")
        val dpMeasure = Regex("""\b\d+\s*dp\b""", RegexOption.IGNORE_CASE)
        val ktFile = Regex("""\b[A-Za-z0-9_]+\.kt\b""")
        val changelogPhrase = Regex("""\b(used to be|previously|still in the code|behind the `[A-Z0-9_]+` constant)\b""", RegexOption.IGNORE_CASE)

        readme.readLines().forEachIndexed { idx, raw ->
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                fenced = !fenced
                return@forEachIndexed
            }
            if (fenced) return@forEachIndexed

            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                val visible = trimmed.replace(linkTarget, "]").length
                if (visible > readmeBulletWall) {
                    violations += "README.md:${idx + 1} bullet is $visible chars (max $readmeBulletWall) — condense it and move details to docs/"
                }
            }
            if (dpMeasure.containsMatchIn(raw)) {
                violations += "README.md:${idx + 1} contains raw dp layout measurement — move UI specs to docs/interface-contract.md"
            }
            if (ktFile.containsMatchIn(raw)) {
                violations += "README.md:${idx + 1} names a .kt source file — implementation internals belong in docs/"
            }
            if (changelogPhrase.containsMatchIn(raw)) {
                violations += "README.md:${idx + 1} contains changelog/history narration — describe only current behaviour"
            }
        }
        assertTrue(
            "README.md readability violations:\n  " + violations.joinToString("\n  "),
            violations.isEmpty(),
        )
    }

    @Test
    fun readmeStaysUserFocusedAndUpToDate() {
        val readme = File(repoRoot(), "README.md")
        assertTrue("README.md is missing", readme.isFile)
        val text = readme.readText()
        val violations = mutableListOf<String>()

        val requiredLinksAndTerms = listOf(
            "github.com/amarzano2005/MobiXournal/releases",
            "docs/guide-index.md",
            "docs/guide-install-android.md",
            "docs/guide-install-windows.md",
            ".mobix",
            ".xopp",
            "Embed PDF backgrounds",
        )
        for (required in requiredLinksAndTerms) {
            if (!text.contains(required)) {
                violations += "README.md is missing required user-facing entry point or format fact: '$required'"
            }
        }

        val detailsStart = text.indexOf("<details>")
        if (detailsStart < 0) {
            violations += "README.md must keep developer build instructions inside a collapsible <details> block"
        } else {
            val userBody = text.substring(0, detailsStart)
            if (userBody.contains("host-build.sh") || userBody.contains("release-apk.sh") || userBody.contains("./gradlew")) {
                violations += "README.md exposes developer build commands above the <details> block"
            }
        }

        if (Regex("""Export As[^\n]*\.pmobix|\.pmobix[^\n]*Export As""", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            violations += "README.md references retired .pmobix in Export As copy"
        }
        if (text.contains("chemistry palette", ignoreCase = true)) {
            violations += "README.md contains obsolete 'chemistry palette' negative note"
        }

        assertTrue(
            "README.md user-focus & regression violations:\n  " + violations.joinToString("\n  "),
            violations.isEmpty(),
        )
    }

    /**
     * Enforces the structural balance between human scannability and search/AI discovery in `README.md`
     * (`docs/doc-governance.md`): explicit above-the-fold summary, plain Markdown bullets in
     * `Why MobiXournal?` (never HTML `<td>` prose cells), and high-signal capability keywords.
     */
    @Test
    fun readmeBalancesHumanReadabilityAndSearchDiscovery() {
        val readme = File(repoRoot(), "README.md")
        assertTrue("README.md is missing", readme.isFile)
        val text = readme.readText()
        val violations = mutableListOf<String>()

        val whyIdx = text.indexOf("## Why MobiXournal?")
        val actionIdx = text.indexOf("## See it in action")
        if (whyIdx < 0 || actionIdx <= whyIdx) {
            violations += "README.md must keep '## Why MobiXournal?' before '## See it in action'"
        } else {
            val headerSlice = text.substring(0, whyIdx)
            val aboveFoldTerms = listOf("open-source", "offline-first", "PDF", "Android", "Windows 11", "Xournal++", ".xopp")
            for (term in aboveFoldTerms) {
                if (!headerSlice.contains(term, ignoreCase = true)) {
                    violations += "README.md above-the-fold summary is missing '$term'"
                }
            }
            val whySlice = text.substring(whyIdx, actionIdx)
            if (whySlice.contains("<td", ignoreCase = true)) {
                violations += "README.md 'Why MobiXournal?' must use plain Markdown bullets, not HTML <td> cells"
            }
            val bulletCount = whySlice.lines().count { it.trimStart().startsWith("- ") }
            if (bulletCount < 3) {
                violations += "README.md 'Why MobiXournal?' should list at least 3 concise Markdown bullets (found $bulletCount)"
            }
        }

        val discoveryTerms = listOf("stylus", "LaTeX", "circuits", "tables", "split view", "PNG", "SVG")
        for (term in discoveryTerms) {
            if (!text.contains(term, ignoreCase = true)) {
                violations += "README.md is missing key capability/search term '$term'"
            }
        }

        assertTrue(
            "README.md human/SEO balance violations:\n  " + violations.joinToString("\n  "),
            violations.isEmpty(),
        )
    }

    /**
     * Keeps `site/index.html` (both JSON-LD `softwareVersion` and visible `vX.Y.Z` labels),
     * `site/sitemap.xml`, `site/robots.txt`, and `.github/workflows/pages.yml` aligned with
     * `app/build.gradle.kts` `versionName` so every release/publish updates the GitHub Pages site.
     */
    @Test
    fun theGitHubPagesSiteMatchesTheBuiltVersion() {
        val root = repoRoot()
        val app = File(root, "app/build.gradle.kts").readText()
        val android = Regex("""versionName\s*=\s*"([^"]+)""").find(app)?.groupValues?.get(1)
        assertTrue("versionName must be readable from app/build.gradle.kts", android != null)
        val siteIndex = File(root, "site/index.html")
        assertTrue("site/index.html is missing", siteIndex.isFile)
        val siteText = siteIndex.readText()
        assertTrue(
            "site/index.html JSON-LD softwareVersion must match app versionName '$android'",
            siteText.contains("\"softwareVersion\": \"$android\""),
        )
        val visibleVersions = Regex("""\bv(\d+\.\d+\.\d+)\b""").findAll(siteText).map { it.groupValues[1] }.toList()
        assertTrue(
            "site/index.html must display v$android and no stale versions (found: ${visibleVersions.distinct()})",
            visibleVersions.isNotEmpty() && visibleVersions.all { it == android },
        )
        val pagesWorkflow = File(root, ".github/workflows/pages.yml").readText()
        val referencedAssets = Regex("""assets/([A-Za-z0-9._-]+)""").findAll(siteText).map { it.groupValues[1] }.toSet()
        for (asset in referencedAssets) {
            assertTrue("site/index.html references missing docs/assets/$asset", File(root, "docs/assets/$asset").isFile)
            assertTrue(".github/workflows/pages.yml must copy docs/assets/$asset", pagesWorkflow.contains(asset))
        }
        val canonical = "https://amarzano2005.github.io/MobiXournal/"
        for (meta in listOf("sitemap.xml", "robots.txt")) {
            val file = File(root, "site/$meta")
            assertTrue("site/$meta is missing", file.isFile)
            assertTrue("site/$meta must reference $canonical", file.readText().contains(canonical))
        }
    }

    /**
     * Nothing at the repository root is an **orphan**.
     *
     * The root is the first thing a reader sees, so what sits there reads as deliberate: a screenshot
     * nobody links, a sample file no test opens, a leftover export. Every root file is therefore either
     * infrastructure (the build, the licence, this doc set's two front doors) or named somewhere in the
     * repo — by a doc, a test or a script, which is also what makes a fixture such as a sample `.xopp`
     * legitimate. Dot-files and anything `.gitignore` covers are exempt: they are the toolchain's, not
     * the reader's.
     */
    @Test
    fun everyFileAtTheRootIsReferenced() {
        val root = repoRoot()
        val ignored = gitignoreMatcher(root)
        val corpus = StringBuilder()
        val skipped = setOf(".git", "build", ".gradle", ".idea", "node_modules", ".kotlin")
        root.walkTopDown()
            .onEnter { it == root || it.name !in skipped }
            .filter { it.isFile && it.extension in referenceTextExtensions }
            .forEach { corpus.append(it.readText()).append('\n') }
        val text = corpus.toString()
        val orphans = root.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") }
            .filter { it.name !in rootInfrastructure && !ignored(it.name) && it.name !in text }
            .map { it.name }
            .sorted()
        assertEquals(
            "these files sit at the repository root and nothing names them — link one from the doc or " +
                "test that uses it, add it to `rootInfrastructure` if it belongs there, or put it in " +
                ".gitignore if it is a local artifact rather than part of the tree",
            emptyList<String>(),
            orphans,
        )
    }

    /**
     * The status vocabulary is spent on one page.
     *
     * `writing-docs.md` defines the six words and `guide-limitations.md` is the only page that may put
     * one against a capability; every other page links it. Four scattered sources in three vocabularies
     * are what the guide layer replaced, and a fifth — a spoke calling a feature "Experimental" in
     * passing — is how that comes back: the reader then holds two answers and no way to tell which the
     * release honours.
     */
    @Test
    fun onlyTheStatusPagesSpendTheStatusWords() {
        val owners = setOf("writing-docs.md", "guide-limitations.md")
        val words = listOf(
            "Supported", "Partially supported", "Experimental",
            "Planned", "Not supported", "Not verified",
        )
        val found = mutableListOf<String>()
        for (file in docsOfRecord()) {
            if (file.name in owners) continue
            file.readLines().forEachIndexed { i, line ->
                for (word in words) {
                    if (Regex("""\\b""" + Regex.escape(word) + """\\b""").containsMatchIn(line)) {
                        found += "${file.name}:${i + 1} states `" + word + "`"
                    }
                }
            }
        }
        // The vocabulary this table replaced: a page that invents its own compounds is how the
        // second system came back the first time.
        for (file in docsOfRecord()) {
            file.readLines().forEachIndexed { i, line ->
                for (retired in listOf("Live & verified", "Stored & verified")) {
                    if (retired in line) found += "${file.name}:${i + 1} uses the retired phrase `$retired`"
                }
            }
        }
        assertTrue(
            "the status vocabulary belongs to `writing-docs.md` (the definition) and " +
                "`guide-limitations.md` (the matrix) — state it there and link the page: $found",
            found.isEmpty(),
        )
    }

    /** A reference to a spoke, as `docs/<name>.md`; the `docs/[name].md` template in the map is not one. */
    private val docReference = Regex("""docs/([A-Za-z0-9/._-]+\.md)""")

    /** A doc path with a placeholder in it — a release's version, a `<topic>`, an elided `...` segment. */
    private val elided = Regex("""(\.\.\.|X\.Y\.Z|\[|<)""")

    /**
     * The root files that are their own justification: the build, the licence, the doc set's front doors.
     * A file added here is a decision to state, the same rule as the source-size ceilings.
     */
    private val rootInfrastructure = setOf(
        "README.md", "AGENTS.md", "LICENSE", "NOTICE", "TODO.toml", "FINISHED.toml",
        "gradle.properties", "gradlew", "gradlew.bat", "settings.gradle.kts", "build.gradle.kts",
    )

    /** The extensions that count as "named somewhere": prose, code, scripts and CI. */
    private val referenceTextExtensions = setOf("md", "toml", "kt", "kts", "py", "sh", "yml", "yaml")

    /** The `.gitignore` patterns, as a matcher for one bare file name at the root. */
    private fun gitignoreMatcher(root: File): (String) -> Boolean {
        val file = File(root, ".gitignore")
        if (!file.isFile) return { false }
        val patterns = file.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("!") }
            .map { it.removePrefix("/").removeSuffix("/") }
            .filter { '/' !in it }
            .map { glob(it) }
        return { name -> patterns.any { it.matches(name) } }
    }

    /** One `.gitignore` glob (`*`, `?`) as a regex over a single file name. */
    private fun glob(pattern: String): Regex =
        Regex("^" + pattern.map { c ->
            when (c) {
                '*' -> ".*"
                '?' -> "."
                else -> Regex.escape(c.toString())
            }
        }.joinToString("") + "$")

    /**
     * The paragraphs of **running prose** in [file], as (first line, last line, characters).
     *
     * A block that begins, anywhere in it, with a structural marker — a heading, a list item, a table
     * row, a quote, an HTML tag, an indented line or a fence — is not prose and is not measured: those
     * are scanned by their shape, and their length is a catalogue rather than a paragraph.
     */
    private fun proseParagraphs(file: File): List<Triple<Int, Int, Int>> {
        val out = mutableListOf<Triple<Int, Int, Int>>()
        val orderedItem = Regex("""^\d+\.\s""")
        val lines = file.readLines()
        var fenced = false
        var start = -1
        var chars = 0
        fun close(end: Int) {
            if (start >= 0) out += Triple(start + 1, end, chars)
            start = -1
            chars = 0
        }
        lines.forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.startsWith("```")) {
                close(i)
                fenced = !fenced
                return@forEachIndexed
            }
            val structural = fenced || line.isEmpty() || raw.startsWith("  ") || raw.startsWith("\t") ||
                line.startsWith("#") || line.startsWith("|") || line.startsWith(">") ||
                line.startsWith("<") || line.startsWith("- ") || line.startsWith("* ") ||
                line.startsWith("---") || line.startsWith("***") || orderedItem.containsMatchIn(line)
            if (structural) {
                close(i)
                return@forEachIndexed
            }
            if (start < 0) start = i
            chars += line.length
        }
        close(lines.size)
        return out
    }

    /**
     * Every link in the checked docs — `](target)` and the front doors' HTML `src`/`href` — as
     * (file, line, target). Code is not prose: fenced blocks
     * and inline spans are skipped, so a dialect example such as `` `[label](url)` `` is not read as a
     * link to a file called `url`.
     */
    private fun links(): List<Triple<File, Int, String>> {
        val out = mutableListOf<Triple<File, Int, String>>()
        for (file in prose()) {
            var fenced = false
            file.readLines().forEachIndexed { i, raw ->
                if (raw.trimStart().startsWith("```")) fenced = !fenced
                if (fenced) return@forEachIndexed
                val line = raw.replace(Regex("`[^`]*`"), " ")
                for (m in Regex("""]\(([^)\s]+)\)""").findAll(line)) {
                    out += Triple(file, i + 1, m.groupValues[1])
                }
                // The README's header is HTML (the logo and the preview image), and a broken image is
                // the same broken link as a broken one written in markdown.
                for (m in Regex("(?:src|href)=\"([^\"]+)\"").findAll(line)) {
                    out += Triple(file, i + 1, m.groupValues[1])
                }
            }
        }
        return out
    }

    /** A backticked slug of three or more words — the shape of a task id, and of little else. */
    private val taskIdLike = Regex("""`([a-z0-9]+(?:-[a-z0-9]+){2,})`""")

    /**
     * Backticked prose that has a task id's shape without being one. Deliberate, the way the source-size
     * ceilings are: adding a line here is a decision to state, not a way round the check.
     */
    private val proseThatLooksLikeATaskId = setOf(
        // Corpus fixture names, written in `mobix-elements.md` to point at the file that keeps each
        // construct: they share the `NN-slug` shape of a task id without being one.
        "08-unknown-top-level-field",
        "09-unknown-nested-fields",
        "11-unknown-vocabulary-values",
        "12-unknown-background-type",
        // An outcome name from the capability contract, which `mobix-schema-spec.md` writes in backticks
        // exactly as `MobixOpenOutcome` spells it — prose, not a task.
        "preserved-but-not-drawn",
    )

    /** Every task id in `TODO.toml` and `FINISHED.toml`: the two files a doc may reference. */
    private fun taskIds(): Set<String> {
        val ids = mutableSetOf<String>()
        for (name in listOf("TODO.toml", "FINISHED.toml")) {
            val file = File(repoRoot(), name)
            if (!file.isFile) continue
            for (line in file.readLines()) {
                Regex("""^\s*id\s*=\s*"([^"]+)"""").find(line)?.let { ids += it.groupValues[1] }
            }
        }
        return ids
    }

    /**
     * A page's lines with its code removed: fenced blocks dropped, inline spans blanked.
     *
     * A guide page illustrates its own rules — the guide index prints a skeleton of a closing section —
     * so the headings and links inside a fence describe the shape instead of being it. Reading them as
     * structure let a page whose own last section had been swallowed still satisfy the rule that its last
     * section is `## How it works`, and a link in an example counted as an owner the page never names.
     */
    private fun withoutCode(text: String): List<String> {
        var fenced = false
        return text.split('\n').mapNotNull { raw ->
            if (raw.trimStart().startsWith("```")) {
                fenced = !fenced
                null
            } else if (fenced) {
                null
            } else {
                raw.replace(Regex("`[^`]*`"), " ")
            }
        }
    }

    /**
     * The docs a guide page leans on: relative links that resolve under `docs/` to something that is
     * neither a guide page, the guide index, nor the architecture index. Those are the spokes whose
     * rules the page quotes, and the ones that have to name the page back.
     */
    private fun ownersOf(page: File): List<File> {
        val linked = Regex("""\]\(([^)\s]+)\)""")
            .findAll(withoutCode(page.readText()).joinToString("\n"))
            .map { it.groupValues[1] }
        return linked
            // A link to the web is a reference, not a mechanism: on Windows `File(docs, "https://…")`
            // throws `Invalid file path`, so this rule passed on Linux and crashed on the host the
            // window is developed on. Only a relative target can name an owner.
            .filter { target ->
                target.isNotEmpty() && "://" !in target && !target.startsWith("/") &&
                    !target.startsWith("mailto:") && !target.startsWith("#")
            }
            .map { target -> File(page.parentFile, target.substringBefore('#')).canonicalFile }
            .filter { file ->
                // The index is not an owner: every task line links it, so counting it here would make
                // the owner rule unfailable.
                file.isFile && file.extension == "md" && file.name != index && file.path.startsWith(docs.canonicalPath) &&
                    file.parentFile?.name != "guide" && !file.name.startsWith("guide-")
            }
            .distinct()
            .toList()
    }

    /**
     * The user-facing task pages: `docs/guide-*.md` today, `docs/guide/<page>.md` after the folder move. The
     * guide index is excluded at both shapes — it is a router, and a router's job is to link pages rather
     * than to own a rule, so the three task-page rules below do not apply to it.
     */
    private fun guidePages(): List<File> {
        val flat = docs.listFiles { f: File -> f.isFile && f.name.startsWith("guide-") && f.extension == "md" }
            ?.filter { it.name != "guide-index.md" }
        val nested = File(docs, "guide")
            .listFiles { f: File -> f.isFile && f.extension == "md" }
            ?.filter { it.name != "index.md" }
        return ((flat ?: emptyList<File>()) + (nested ?: emptyList<File>())).sortedBy { it.name }
    }

    /** The docs under the budget and heading rules: everything in `docs/`, minus the release archive. */
    private fun checkable(): List<File> =
        (spokes() + listOf(docs.resolve("tools.md"), docs.resolve(index))).distinct().sorted()

    /**
     * The docs under the duplication, code-path and link rules: the same set, plus the three front doors a
     * person actually opens — the README, the agent guide and the contributor guide. `DOCUMENTATION_AUDIT.md`
     * is deliberately outside them: it is a historical record kept as it was written, not a live page.
     */
    private fun prose(): List<File> = (
        checkable() + listOf(
            File(repoRoot(), "README.md"),
            File(repoRoot(), "AGENTS.md"),
            File(repoRoot(), "CONTRIBUTING.md"),
        )
        ).filter { it.isFile }

    /** Every architecture spoke: the markdown files under `docs/` that are not the index or tools. */
    private fun spokes(): List<File> =
        docs.listFiles { f: File -> f.isFile && f.extension == "md" }!!
            .filter { it.name != index && it.name != "tools.md" }
            .sortedBy { it.name }

    /** Every repository file, as a `/`-joined path from the root, for [everyCodeFileADocNamesExists]. */
    private fun repoFiles(): List<String> {
        val out = mutableListOf<String>()
        val root = repoRoot()
        val skipped = setOf(".git", "build", ".gradle", ".idea", "node_modules", ".kotlin")
        root.walkTopDown()
            .onEnter { it == root || it.name !in skipped }
            .filter { it.isFile }
            .forEach { out += it.relativeTo(root).invariantSeparatorsPath }
        return out
    }

    /** Every heading of [text], code fences skipped. */
    private fun headings(text: String): List<String> {
        var fenced = false
        return text.split('\n').mapNotNull { raw ->
            if (raw.trimStart().startsWith("```")) fenced = !fenced
            if (fenced) null else Regex("""^#{1,6}\s+(.*)$""").find(raw)?.groupValues?.get(1)?.trim()
        }
    }

    /** The heading's anchor, the way GitHub derives it (which is how the docs write links). */
    private fun slug(heading: String): String {
        Regex("""\{#([^}]+)}""").find(heading)?.let { return it.groupValues[1] }
        return heading.lowercase()
            .filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }
            .replace(' ', '-')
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

    private val docs: File get() = File(repoRoot(), "docs")
}
