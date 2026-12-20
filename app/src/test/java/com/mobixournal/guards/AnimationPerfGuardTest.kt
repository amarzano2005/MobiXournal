package com.mobixournal.guards

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mechanical guard pinning the Android animation, draw-phase, stability, and Baseline Profile
 * invariants introduced to prevent silent performance regressions during future refactors.
 *
 * Companion to [CanvasFluidityGuardTest] (frame pacing & direct-paint bans) and
 * [MotionContractGuardTest] (shared resize/expand primitives).
 */
class AnimationPerfGuardTest {

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "AGENTS.md").isFile && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("no repository root above ${File(".").absolutePath}")
    }

    private fun readSource(relativePath: String): String {
        val file = File(repoRoot(), relativePath)
        assertTrue("expected file at $relativePath", file.isFile)
        return file.readText()
    }

    /** Body of the first [signature] occurrence up to its matching closing brace (skipping params). */
    private fun functionBody(text: String, signature: String): String {
        val start = text.indexOf(signature)
        assertTrue("missing signature `$signature`", start >= 0)
        val paramsOpen = text.indexOf('(', start)
        var scanFrom = start
        if (paramsOpen >= 0 && paramsOpen < text.indexOf('{', start).takeIf { it >= 0 } ?: text.length) {
            var pDepth = 0
            for (i in paramsOpen until text.length) {
                when (text[i]) {
                    '(' -> pDepth++
                    ')' -> {
                        pDepth--
                        if (pDepth == 0) {
                            scanFrom = i + 1
                            break
                        }
                    }
                }
            }
        }
        var depth = 0
        val opened = text.indexOf('{', scanFrom)
        assertTrue("missing opening brace after `$signature`", opened >= 0)
        for (i in opened until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(opened, i + 1)
                }
            }
        }
        return text.substring(opened)
    }

    /** Parameter list of the first [signature] occurrence, handling nested lambdas/parens. */
    private fun parameterList(text: String, signature: String): String {
        val start = text.indexOf(signature)
        assertTrue("missing signature `$signature`", start >= 0)
        val open = text.indexOf('(', start)
        assertTrue("missing `(` after `$signature`", open >= 0)
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return text.substring(open, i + 1)
                }
            }
        }
        error("unclosed parameter list for `$signature`")
    }

    @Test
    fun `editorPaneView reads initial chrome insets only inside AndroidView factory`() {
        val body = functionBody(
            readSource("app/src/main/java/com/mobixournal/ui/EditorRegions.kt"),
            "fun EditorPaneView(",
        )
        val factoryIndex = body.indexOf("factory = {")
        val snapshotIndex = body.indexOf("snapshotForPane(")
        assertTrue("EditorPaneView must host AndroidView factory", factoryIndex >= 0)
        assertTrue(
            "EditorPaneView must read snapshotForPane inside AndroidView factory, not in composition",
            snapshotIndex > factoryIndex,
        )
    }

    @Test
    fun `documentNavigationWorkspace passes progress lambdas to SyncNavigationInsets`() {
        val text = readSource("app/src/main/java/com/mobixournal/ui/DocumentNavigationPanel.kt")
        val signature = parameterList(text, "private fun SyncNavigationInsets(")
        assertTrue(
            "SyncNavigationInsets must accept railProgressProvider: () -> Float",
            signature.contains("railProgressProvider: () -> Float"),
        )
        assertTrue(
            "SyncNavigationInsets must accept laneProgressProvider: () -> Float",
            signature.contains("laneProgressProvider: () -> Float"),
        )
    }

    @Test
    fun `focusFloatingBar defers morph, jelly, and slide reads to layout and draw phases`() {
        val text = readSource("app/src/main/java/com/mobixournal/ui/FocusFloatingBar.kt")
        assertFalse(
            "FocusModeFloatingBarCanvas must not delegate `val morphProgress by animateFloatAsState` in composition",
            text.contains("val morphProgress by animateFloatAsState("),
        )
        assertTrue(
            "LiquidMorphBarLayout must accept morphProgressProvider: () -> Float",
            text.contains("morphProgressProvider: () -> Float"),
        )
        val capsule = functionBody(text, "private fun FocusGlassBarCapsule(")
        val surfaceIndex = capsule.indexOf("Surface(")
        assertTrue("FocusGlassBarCapsule must render Surface", surfaceIndex >= 0)
        val beforeSurface = capsule.substring(0, surfaceIndex)
        assertFalse(
            "FocusGlassBarCapsule must not read edgeSlide.value in composition before Surface",
            beforeSurface.contains("edgeSlide.value"),
        )
        assertFalse(
            "FocusGlassBarCapsule must not read jellyScaleProvider() in composition before Surface",
            beforeSurface.contains("jellyScaleProvider()"),
        )
        val handle = functionBody(text, "private fun FocusBarDragHandle(")
        assertTrue("FocusBarDragHandle must draw pill via drawBehind", handle.contains(".drawBehind {"))
    }

    @Test
    fun `floatingGlass caches rim brushes and defers dialog scrim alpha to drawBehind`() {
        val text = readSource("app/src/main/java/com/mobixournal/ui/theme/FloatingGlass.kt")
        val rim = functionBody(text, "internal fun Modifier.floatingRim(")
        assertTrue(
            "Modifier.floatingRim must use drawWithCache so Brush/Stroke objects are not allocated per frame",
            rim.contains("drawWithCache {"),
        )
        val dialog = functionBody(text, "fun InWindowFloatingDialog(")
        assertFalse(
            "InWindowFloatingDialog must not delegate scrimAlpha by animateFloatAsState in composition",
            dialog.contains("val scrimAlpha by animateFloatAsState("),
        )
        assertTrue(
            "InWindowFloatingDialog must draw scrim inside drawBehind",
            dialog.contains(".drawBehind { drawRect(ModalScrim.copy(alpha = scrimAlphaState.value)) }"),
        )
    }

    @Test
    fun `reorderKit and splitLayout keep animated reads out of composition`() {
        val reorder = functionBody(
            readSource("app/src/main/java/com/mobixournal/ui/ReorderKit.kt"),
            "internal fun ReorderableItemContainer(",
        )
        assertFalse(
            "ReorderableItemContainer must not delegate pickupLift by animateFloatAsState in composition",
            reorder.contains("val pickupLift by animateFloatAsState("),
        )
        assertTrue(
            "ReorderableItemContainer must use rememberReorderGlideProvider",
            reorder.contains("rememberReorderGlideProvider("),
        )
        assertTrue(
            "ReorderableItemContainer must draw background/rim/landing line inside drawBehind",
            reorder.contains(".drawBehind {"),
        )

        val splitText = readSource("app/src/main/java/com/mobixournal/ui/SplitLayout.kt")
        val seam = functionBody(splitText, "private fun SplitSeamOverlay(")
        val boxIndex = seam.indexOf("Box(")
        assertTrue("SplitSeamOverlay must render Box", boxIndex >= 0)
        assertFalse(
            "SplitSeamOverlay must not read topInsetPxProvider() in composition before Box",
            seam.substring(0, boxIndex).contains("topInsetPxProvider()"),
        )
        val grip = functionBody(splitText, "private fun SplitGripPill(")
        assertFalse(
            "SplitGripPill must not animate width/height via animateDpAsState (triggers per-frame relayout)",
            grip.contains("animateDpAsState("),
        )
        assertTrue("SplitGripPill must draw capsule via drawBehind", grip.contains(".drawBehind {"))
    }

    @Test
    fun `hot UI state holders are annotated Stable and PaneState uses primitive state`() {
        val paneState = readSource("app/src/main/java/com/mobixournal/ui/PaneState.kt")
        assertTrue("PaneState must be @Stable", paneState.contains("@Stable\nclass PaneState") || paneState.contains("@Stable\r\nclass PaneState"))
        val floatFields = listOf("zoom", "scrollY", "scrollX", "contentHeight", "viewportHeight")
        for (field in floatFields) {
            assertTrue(
                "PaneState.$field must use mutableFloatStateOf to avoid boxing",
                paneState.contains("var $field by mutableFloatStateOf("),
            )
        }
        val intFields = listOf("pageCount", "currentPage", "searchCurrent", "searchTotal", "documentVersion")
        for (field in intFields) {
            assertTrue(
                "PaneState.$field must use mutableIntStateOf to avoid boxing",
                paneState.contains("var $field by mutableIntStateOf("),
            )
        }

        val editorUi = readSource("app/src/main/java/com/mobixournal/ui/EditorUiState.kt")
        assertTrue("EditorUiState must be @Stable", Regex("""@Stable\s+class EditorUiState""").containsMatchIn(editorUi))
        assertTrue("TextDefaults must be @Stable", Regex("""@Stable\s+class TextDefaults""").containsMatchIn(editorUi))

        val tabStrip = readSource("app/src/main/java/com/mobixournal/ui/TabStrip.kt")
        assertTrue("TabsUiState must be @Stable", Regex("""@Stable\s+data class TabsUiState""").containsMatchIn(tabStrip))
    }

    @Test
    fun `baseline profile and profileinstaller remain configured`() {
        val profile = File(repoRoot(), "app/src/main/baseline-prof.txt")
        assertTrue("app/src/main/baseline-prof.txt must exist", profile.isFile)
        val profileText = profile.readText()
        assertTrue(
            "baseline-prof.txt must contain ART HSPL hot-method rules",
            profileText.contains("HSPLcom/mobixournal/"),
        )
        val appBuild = readSource("app/build.gradle.kts")
        assertTrue(
            "app/build.gradle.kts must include implementation(libs.androidx.profileinstaller)",
            appBuild.contains("implementation(libs.androidx.profileinstaller)"),
        )
        val catalog = readSource("gradle/libs.versions.toml")
        assertTrue(
            "gradle/libs.versions.toml must declare androidx-profileinstaller",
            catalog.contains("androidx-profileinstaller"),
        )
    }
}
