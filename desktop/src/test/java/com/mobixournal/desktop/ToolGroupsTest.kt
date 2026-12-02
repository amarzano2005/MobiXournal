package com.mobixournal.desktop

import com.mobixournal.desktop.tools.opensSubmenu
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.shell.toolPickerKey
import com.mobixournal.desktop.tools.DESKTOP_TOOLS_THAT_ACT
import com.mobixournal.desktop.tools.DESKTOP_TOOLS_WITHOUT_A_SLOT
import com.mobixournal.desktop.tools.DESKTOP_TOOL_GROUPS
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.SlotClick
import com.mobixournal.desktop.tools.ToolSelection
import com.mobixournal.desktop.tools.groupOf
import com.mobixournal.desktop.tools.slotClick
import com.mobixournal.desktop.tools.toggledPicker
import com.mobixournal.desktop.tools.toolForShortcut
import com.mobixournal.desktop.tools.toolNamed

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strips' **groups**: one slot per family, a chevron on the ones that hold more than a tool, and every
 * member reachable by the key it prints.
 *
 * The claim this file protects is the map's own: a slot is only shown when the canvas acts on it, so the
 * window can no longer offer a Text or a Circuit that does nothing. Two drifts fail here — a group listing
 * a tool the canvas ignores, and an acting tool that no group offers (a tool the user can only reach by
 * knowing its letter).
 */
class ToolGroupsTest {

    @Test
    fun `every slot holds tools the window acts on`() {
        for (group in DESKTOP_TOOL_GROUPS) {
            for (tool in group.members) {
                assertTrue("$tool has a slot but the canvas ignores it", tool in DESKTOP_TOOLS_THAT_ACT)
            }
        }
    }

    @Test
    fun `the retired PDF text tool keeps its shortcut and loses its slot`() {
        // Reading a PDF's words is a double click with any ink tool, so the strip must not offer a mode for it.
        assertNull("no slot draws Select text (PDF)", groupOf(DesktopTool.PDF_TEXT_SELECT))
        assertTrue("but the entry still acts on the page", DesktopTool.PDF_TEXT_SELECT in DESKTOP_TOOLS_THAT_ACT)
        assertTrue("and Shift+S still names it", DesktopTool.PDF_TEXT_SELECT in DESKTOP_TOOLS_WITHOUT_A_SLOT)
        assertEquals(
            "the keyboard entry the shortcut table prints",
            DesktopTool.PDF_TEXT_SELECT,
            toolForShortcut("Shift+S"),
        )
    }

    @Test
    fun `a stored PDF text preference comes back on the ordinary Select`() {
        // A window that saved the retired tool opens on the marquee — the ordinary Select — not on a tool no
        // strip can show and not on the pen.
        assertEquals(DesktopTool.MARQUEE, toolNamed("PDF_TEXT_SELECT", DesktopTool.PEN))
        assertEquals(DesktopTool.MARQUEE, toolNamed(" MARQUEE ", DesktopTool.PEN))
        assertEquals(DesktopTool.PEN, toolNamed("SOMETHING_GONE", DesktopTool.PEN))
    }

    @Test
    fun `every acting tool has a door, a slot or another surface`() {
        val offered = DESKTOP_TOOL_GROUPS.flatMap { it.members }.toSet()
        assertEquals(
            "these tools act but neither a slot nor another surface reaches them",
            emptySet<DesktopTool>(),
            DESKTOP_TOOLS_THAT_ACT - offered - DESKTOP_TOOLS_WITHOUT_A_SLOT,
        )
        assertTrue(
            "a tool named as slot-less must still act, or the exception hides a dead tool",
            DESKTOP_TOOLS_THAT_ACT.containsAll(DESKTOP_TOOLS_WITHOUT_A_SLOT),
        )
    }

    @Test
    fun `no tool is offered twice`() {
        val offered = DESKTOP_TOOL_GROUPS.flatMap { it.members }
        assertEquals("a tool sits in two slots", offered.size, offered.toSet().size)
    }

    @Test
    fun `a group faces its first member until one of its own is picked`() {
        val erasers = groupOf(DesktopTool.ERASER_WHOLE)!!
        assertSame("the group is reached from either member", erasers, groupOf(DesktopTool.ERASER))
        assertEquals(DesktopTool.ERASER, erasers.face)
        assertEquals(
            "an unpicked group shows its face",
            DesktopTool.ERASER,
            erasers.faceFor(ToolSelection(DesktopTool.PEN)),
        )
        assertEquals(
            "the picked member is the slot's face",
            DesktopTool.ERASER_WHOLE,
            erasers.faceFor(ToolSelection(DesktopTool.ERASER_WHOLE)),
        )
    }

    @Test
    fun `only a group with more than one member carries a picker`() {
        assertFalse("the pen has nothing to pick from", groupOf(DesktopTool.PEN)!!.hasPicker)
        assertTrue(groupOf(DesktopTool.ERASER)!!.hasPicker)
        assertFalse(
            "a figure drawn from a slot of its own carries no picker",
            groupOf(DesktopTool.AXES)!!.hasPicker,
        )
        assertFalse(
            "a figure is a slot of its own: its kinds are its submenu, not its members",
            groupOf(DesktopTool.POLYGON)!!.hasPicker,
        )
        assertTrue(
            "but the slot still opens the polygon's side count",
            groupOf(DesktopTool.POLYGON)!!.opensSubmenu(),
        )
    }

    /**
     * The scope's own done condition: **no slot is dead**. Every tool the enum names now acts and is
     * offered — Text was the last one waiting (`desktop-text-slot-and-in-place-field`) — so a new tool
     * added without its behaviour fails here rather than being drawn as a button that does nothing.
     */
    @Test
    fun `every tool in the strip acts, so no slot is dead`() {
        val offered = DESKTOP_TOOL_GROUPS.flatMap { it.members }.toSet()
        assertEquals(
            "every tool is offered, but one reached from the audio pill is not a slot",
            DesktopTool.entries.toSet() - DESKTOP_TOOLS_WITHOUT_A_SLOT,
            offered,
        )
        assertEquals("and every one acts", DesktopTool.entries.toSet(), DESKTOP_TOOLS_THAT_ACT)
        assertNotNull("Text included", groupOf(DesktopTool.TEXT))
        assertNull("and the audio tap, which the pill reaches", groupOf(DesktopTool.AUDIO))
    }

    @Test
    fun `alt and down opens the picked tool's picker and closes it again`() {
        assertTrue("Alt+Down is the picker's key", toolPickerKey(Key.DirectionDown, alt = true))
        assertFalse("a bare Down is next page", toolPickerKey(Key.DirectionDown, alt = false))

        val erasers = DESKTOP_TOOL_GROUPS.indexOfFirst { DesktopTool.ERASER in it.members }
        val eraser = ToolSelection(DesktopTool.ERASER)
        assertEquals("the key opens the group of the picked tool", erasers, toggledPicker(null, eraser))
        assertNull("the same key closes it", toggledPicker(erasers, eraser))
        assertNull(
            "a lone tool has no picker to open",
            toggledPicker(null, ToolSelection(DesktopTool.PEN)),
        )
    }

    @Test
    fun `clicking the picked slot opens its picker instead of doing nothing`() {
        val erasers = groupOf(DesktopTool.ERASER)!!
        assertEquals(
            "the first click arms the group's face",
            SlotClick.Pick(DesktopTool.ERASER),
            slotClick(erasers, ToolSelection(DesktopTool.PEN)),
        )
        assertEquals(
            "clicking the slot that is already picked asks which member",
            SlotClick.OpenPicker,
            slotClick(erasers, ToolSelection(DesktopTool.ERASER)),
        )
        assertEquals(
            "the rule follows the member, not the face",
            SlotClick.OpenPicker,
            slotClick(erasers, ToolSelection(DesktopTool.ERASER_WHOLE)),
        )
        assertEquals(
            "a lone tool has no submenu, so a second click is still a pick",
            SlotClick.Pick(DesktopTool.PEN),
            slotClick(groupOf(DesktopTool.PEN)!!, ToolSelection(DesktopTool.PEN)),
        )
    }

    @Test
    fun `a circuit slot's palette is its submenu, and it takes two clicks too`() {
        // The family slot holds one member — the family itself — so `hasPicker` is false and the palette of
        // parts is the slot's real submenu. Without this, a double click on a circuit slot did nothing.
        val circuits = groupOf(DesktopTool.CIRCUIT)!!
        assertTrue("the passive palette is a submenu", circuits.opensSubmenu())
        assertEquals(
            "the first click only arms the slot",
            SlotClick.Pick(DesktopTool.CIRCUIT),
            slotClick(circuits, ToolSelection(DesktopTool.PEN)),
        )
        assertEquals(
            "the second click opens the palette of parts",
            SlotClick.OpenPicker,
            slotClick(circuits, ToolSelection(DesktopTool.CIRCUIT)),
        )
        assertFalse("a lone inking tool has no submenu", groupOf(DesktopTool.PEN)!!.opensSubmenu())
    }

    @Test
    fun `every member of a group is reachable without the picker`() {
        // The rule the picker must not break: it re-faces a slot, it never changes a key.
        for (group in DESKTOP_TOOL_GROUPS) {
            for (member in group.members) {
                assertSame(
                    "${member.label} is only reachable from the picker",
                    member,
                    toolForShortcut(member.shortcut),
                )
            }
        }
    }

    /**
     * The tablet's rail, as the window now draws it: every figure is a **slot of its own**, one click
     * each, and the triangle, the trapezoid and the polygon carry their variants in their own menus.
     */
    @Test
    fun `every figure is a slot of its own, in the order the rail draws them`() {
        val figures = listOf(
            DesktopTool.LINE,
            DesktopTool.RECTANGLE,
            DesktopTool.ELLIPSE,
            // The two arrowheads are one slot: the second member of the arrow's, as the erasers are.
            DesktopTool.ARROW,
            DesktopTool.AXES,
        )
        for (figure in figures - setOf(DesktopTool.LINE, DesktopTool.ARROW)) {
            assertEquals("${figure.label} shares a slot", listOf(figure), groupOf(figure)!!.members)
        }
        assertEquals(
            "the figures keep the strip's order, one slot each",
            figures,
            DESKTOP_TOOL_GROUPS.map { it.face }.filter {
                it in (figures + DesktopTool.SPLINE + DesktopTool.DOUBLE_ARROW).toSet()
            },
        )
        assertEquals(
            "spline shares the line slot, matching mobile",
            listOf(DesktopTool.LINE, DesktopTool.SPLINE),
            groupOf(DesktopTool.SPLINE)!!.members,
        )
        assertEquals(
            "the double arrow is the arrow slot's second member",
            listOf(DesktopTool.ARROW, DesktopTool.DOUBLE_ARROW),
            groupOf(DesktopTool.DOUBLE_ARROW)!!.members,
        )
        val stemFigures = listOf(DesktopTool.TRIANGLE, DesktopTool.TRAPEZOID, DesktopTool.POLYGON)
        for (figure in stemFigures) {
            assertEquals("${figure.label} shares a slot", listOf(figure), groupOf(figure)!!.members)
            assertTrue("${figure.label} opens its own menu", groupOf(figure)!!.opensSubmenu())
        }
        assertEquals(
            "the three figures keep the tablet's order, one slot each",
            stemFigures,
            DESKTOP_TOOL_GROUPS.map { it.face }.filter { it in stemFigures.toSet() },
        )
    }
}
