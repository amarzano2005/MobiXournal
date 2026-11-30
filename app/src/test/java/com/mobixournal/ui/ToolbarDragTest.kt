package com.mobixournal.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarDragTest {
    private val heights = listOf(64, 40, 68, 64)

    @Test
    fun dropFollowsActualRowCentersAcrossAShorterDividerInEitherDirection() {
        val down = ToolbarDrag(index = 0, startY = 200f, pointerY = 251f, startScroll = 0)
        assertEquals(0, down.target(heights, 0))
        assertEquals(1, down.copy(pointerY = 252f).target(heights, 0))
        assertEquals(2, down.copy(pointerY = 306f).target(heights, 0))
        assertEquals(3, down.copy(pointerY = 800f).target(heights, 0))

        val up = ToolbarDrag(index = 2, startY = 306f, pointerY = 253f, startScroll = 0)
        assertEquals(2, up.target(heights, 0))
        assertEquals(1, up.copy(pointerY = 252f).target(heights, 0))
        assertEquals(0, up.copy(pointerY = 200f).target(heights, 0))
    }

    @Test
    fun stationaryFingerMovesAcrossRowsWhenPageScrollsUnderIt() {
        val drag = ToolbarDrag(index = 0, startY = 240f, pointerY = 240f, startScroll = 30)
        assertEquals(0, drag.target(heights, 30))
        assertEquals(2, drag.target(heights, 136))
        assertEquals(0, drag.target(listOf(64, 0, 68, 64), 136))
    }

    @Test
    fun layerSlotChangesAtHalfARowIncludingScrollTravel() {
        val drag = ToolbarDrag(index = 1, startY = 200f, pointerY = 216f, startScroll = 10)
        assertEquals(1, drag.nearestSlot(pitch = 48, lastIndex = 3, scroll = 17))
        assertEquals(2, drag.nearestSlot(pitch = 48, lastIndex = 3, scroll = 18))
        assertEquals(0, drag.copy(pointerY = 175f).nearestSlot(pitch = 48, lastIndex = 3, scroll = 10))
    }

    @Test
    fun secondaryOrderPreservesVisibilityAndDividerIdentityAndUpdatesMirroredShapes() {
        val original = AppSettings(
            shapeOrder = listOf("SQUARE", "LINE"),
            shapeHidden = setOf("SQUARE", "TRIANGLE"),
            topBarHidden = setOf("ellipse"),
        )
        val factoryIds = orderedTopBarItems(original.topBarOrder).map { it.id }
        val ids = factoryIds + nextDividerId(factoryIds)
        val from = ids.indexOf("rectangle")
        val moved = moveId(ids, from, ids.lastIndex - from)
        val updated = original.withSecondaryToolbarOrder(moved)
        assertEquals(moved, orderedTopBarItems(updated.topBarOrder).map { it.id })
        assertEquals(original.topBarHidden, updated.topBarHidden)
        assertEquals(original.shapeHidden, updated.shapeHidden)
        assertEquals(setOf("triangle", "ellipse"), updated.secondaryToolbarHidden())
        assertTrue(isDividerId(moved[moved.lastIndex - 1]))
        assertEquals(listOf("RECTANGLE", "SQUARE"), updated.shapeOrder.takeLast(2))
    }
}
