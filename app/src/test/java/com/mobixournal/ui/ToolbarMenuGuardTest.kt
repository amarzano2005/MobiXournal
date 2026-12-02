package com.mobixournal.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app has exactly **one** menu material: `ToolbarMenu` (see `ToolbarPopup.kt`), which pins a
 * pop-up's fill to the toolbars' own colour and its corner to the chrome's own. A raw
 * `DropdownMenu` anywhere else silently brings Material3's paler, squarer panel back — it compiles,
 * it looks nearly right, and the difference is only visible by eye on a device, which is exactly the
 * kind of regression that survives review. So the invariant is checked mechanically instead: only
 * the file that *defines* the wrapper may call `DropdownMenu`.
 *
 * The check reads the source tree because that is where the mistake happens: `DropdownMenu` is not
 * a parameter of anything we control, so no runtime assertion can see a second call site. Unit tests
 * run with the module directory as their working directory, hence the `src/main/java` path;
 * [mainSources] fails loudly rather than passing vacuously if it is run from somewhere else.
 */
class ToolbarMenuGuardTest {

    @Test
    fun aRestoredPopupKeepsItsPositionAndWidth() {
        val provider = ToolbarPopupPositionProvider(Density(1f)) { }
        val screen = IntSize(900, 600)
        val size = IntSize(320, 280)
        val anchor = IntRect(20, 220, 68, 268)
        val original = provider.calculatePosition(anchor, screen, LayoutDirection.Ltr, size)
        provider.retainPlacement()

        assertEquals(320, provider.retainedWidth)
        assertEquals(original, provider.calculatePosition(IntRect(20, 190, 68, 238), screen, LayoutDirection.Ltr, size))
        assertEquals(IntOffset(20, 238),
            provider.calculatePosition(IntRect(20, 190, 68, 238), IntSize(600, 900), LayoutDirection.Ltr, size))
    }

    /**
     * A call of Material3's menu, not of its items: `\b` after `DropdownMenu` keeps
     * `DropdownMenuItem(` — which every pop-up legitimately uses — out of the match.
     */
    private val menuCall = Regex("""\bDropdownMenu\s*\(""")

    @Test
    fun noRawDropdownMenuAnywhere() {
        // Every menu is a `Popup` of the app's own now — the Material menu was the fallback for the old
        // "animations off" setting, and with that switch gone there is no reason for one to exist. A
        // stray `DropdownMenu(` would bring back a paler, squarer panel with Material's motion.
        val offenders = mainSources().filter { menuCall.containsMatchIn(it.readText()) }
        assertEquals(
            "a pop-up must be built with ToolbarMenu(...), not a raw DropdownMenu(...) — " +
                "callers found: ${offenders.map { it.path }}",
            0,
            offenders.size,
        )
        val owner = mainSources().first { it.readText().contains("fun ToolbarMenu(") }
        assertTrue(
            "the wrapper itself must not fall back to the Material menu either (${owner.path})",
            !menuCall.containsMatchIn(owner.readText()),
        )
    }

    /**
     * A pop-up **leaves** as well as arrives.
     *
     * Its window is its own, and Compose tears that window down between two frames the instant the flag
     * clears — which is why the menu used to play its arrival and vanish (reported as "it only animates
     * one way"). The window therefore has to sit inside `DialogPresence(expanded)`, the same hold every
     * floating dialog uses, and must not return early on the flag: an early return *is* the window being
     * taken away before the departure can be drawn.
     */
    @Test
    fun aPopupIsHeldComposedForItsExit() {
        val owner = mainSources().first { it.readText().contains("fun ToolbarMenu(") }.readText()
        assertTrue(
            "ToolbarMenu must hold its window with DialogPresence(expanded), or the exit is cut off",
            owner.contains("DialogPresence(expanded)"),
        )
        assertFalse(
            "and must not return early on the flag — that is the window torn down mid-arrival",
            owner.contains("if (!expanded) return"),
        )
        // And the spring must be the outer layer: composed after the fill it holds only the panel's
        // children, so the glass lands opaque and full-size and only the rows inside it move.
        // The words of the fill call are not pinned — a settings list brings the settings panel's fill
        // instead of the floating glass, and `ColorContractGuardTest` pins that default. The order is.
        val spring = owner.indexOf(".liquidGlassSpringAnimation(")
        val fill = owner.indexOf(".background(", startIndex = spring)
        assertTrue(
            "the spring must wrap the fill, not sit inside it (animation before clip/background)",
            spring >= 0 && fill > spring,
        )
    }

    /**
     * The pattern is the guard, so it is guarded: `DropdownMenuItem(` must not match it, or every
     * pop-up in the app would be reported as an offender and the failure would be noise.
     */
    @Test
    fun thePatternDoesNotFireOnMenuItems() {
        assertTrue("a menu item is not a menu", !menuCall.containsMatchIn("DropdownMenuItem("))
        assertTrue("nor is an import", !menuCall.containsMatchIn("import androidx.compose.material3.DropdownMenu"))
        assertTrue("but a call is", menuCall.containsMatchIn("DropdownMenu("))
        assertTrue("however it is qualified", menuCall.containsMatchIn("androidx.compose.material3.DropdownMenu("))
    }

    @Test
    fun noSystemToastMakeTextInMainSources() {
        val toastCall = Regex("""\bToast\.makeText\s*\(""")
        val offenders = mainSources().filter { toastCall.containsMatchIn(it.readText()) }.map { it.path }
        assertTrue(
            "System Toast.makeText violates docs/interface-contract.md (use GlassToastHost / LocalShowToast): $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun glassToastsAndNoticesUseFloatingSurfaceAndDialogPresence() {
        for (name in listOf("GlassToast.kt", "PdfTextReadinessPill.kt")) {
            val file = mainSources().first { it.name == name }
            val text = file.readText()
            assertTrue("$name must use FloatingSurface", text.contains("FloatingSurface("))
            assertTrue("$name must use DialogPresence", text.contains("DialogPresence("))
            assertTrue("$name must use liquidGlassSpringAnimation", text.contains("liquidGlassSpringAnimation("))
            assertFalse("$name must not fall back to raw Material Surface(", Regex("""\bSurface\s*\(""").containsMatchIn(text))
            assertFalse("$name must not use AnimatedVisibility(", text.contains("AnimatedVisibility("))
        }
    }

    /** Every Kotlin source file of the app's main source set. */
    private fun mainSources(): List<File> {
        val root = listOf(File("src/main/java"), File("app/src/main/java"))
            .firstOrNull { it.isDirectory }
            ?: error(
                "no main source set from ${File(".").absolutePath}: this test must run with the " +
                    "module directory (app/) as its working directory",
            )
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }
}
