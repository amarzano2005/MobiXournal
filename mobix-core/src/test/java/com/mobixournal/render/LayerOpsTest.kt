package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure tests for the layer-management operations. */
class LayerOpsTest {

    private fun dot(x: Double) = Stroke(Tool.PEN, 0, "round", listOf(StrokePoint(x, 0.0, 1.0)), true)
    private fun page(vararg layers: Layer) =
        Page(100.0, 100.0, Background.Solid(0, "plain"), layers.toList())

    @Test fun addAppendsAnEmptyTopLayer() {
        val p = page(Layer(listOf(dot(1.0))))
        val (out, idx) = LayerOps.add(p)
        assertEquals(2, out.layers.size)
        assertEquals(1, idx)
        assertTrue(out.layers[1].elements.isEmpty())
        assertEquals(1, out.layers[0].elements.size) // existing content untouched
    }

    @Test fun removeKeepsAtLeastOneLayer() {
        val single = page(Layer(listOf(dot(1.0))))
        assertEquals(single, LayerOps.remove(single, 0)) // refuses to drop the last layer

        val two = page(Layer(listOf(dot(1.0))), Layer(listOf(dot(2.0))))
        val out = LayerOps.remove(two, 0)
        assertEquals(1, out.layers.size)
        assertEquals("Layer 2", out.layers[0].name)
        assertEquals(2.0, (out.layers[0].elements[0] as Stroke).points[0].x, 1e-9)
    }

    @Test fun renameSetsAndClears() {
        val p = page(Layer(emptyList()))
        assertEquals("Sketch", LayerOps.rename(p, 0, "Sketch").layers[0].name)
        assertNull(LayerOps.rename(p, 0, "   ").layers[0].name)
    }

    @Test fun moveReordersLayers() {
        val p = page(Layer(listOf(dot(0.0)), "a"), Layer(listOf(dot(1.0)), "b"), Layer(listOf(dot(2.0)), "c"))
        val out = LayerOps.move(p, 0, 2)
        assertEquals(listOf("b", "c", "a"), out.layers.map { it.name })
    }

    @Test fun reorderingKeepsGeneratedLabelsWithTheirLayers() {
        val base = Layer(listOf(dot(0.0)))
        val middle = Layer(listOf(dot(1.0)))
        val top = Layer(listOf(dot(2.0)), "Layer 2")
        val original = page(base, middle, top)
        assertEquals(listOf("Layer 1", "Layer 4", "Layer 2"), LayerOps.labels(original))

        val reordered = LayerOps.move(original, 1, 0)
        assertEquals(listOf(middle.copy(name = "Layer 4"), base.copy(name = "Layer 1"), top), reordered.layers)
        assertEquals(listOf("Layer 4", "Layer 1", "Layer 2"), LayerOps.labels(reordered))
    }

    @Test fun mergeDownCombinesIntoTheLayerBelow() {
        val attrs = mapOf("custom" to "base")
        val p = page(Layer(listOf(dot(1.0)), "base", attrs), Layer(listOf(dot(2.0)), "top"))
        val out = LayerOps.mergeDown(p, 1)
        assertEquals(1, out.layers.size)
        assertEquals("base", out.layers[0].name) // the surviving layer keeps its own name
        assertEquals(attrs, out.layers[0].extraAttrs)
        // Upper layer's elements land after the lower one's, preserving z-order.
        assertEquals(listOf(1.0, 2.0), out.layers[0].elements.map { (it as Stroke).points[0].x })
    }

    @Test fun removingOrMergingKeepsTheNamesOfSurvivingLayers() {
        val base = Layer(listOf(dot(0.0)))
        val named = Layer(listOf(dot(1.0)), "Layer 3")
        val top = Layer(listOf(dot(2.0)))
        val original = page(base, named, top)
        assertEquals(listOf("Layer 1", "Layer 3", "Layer 4"), LayerOps.labels(original))

        val removed = LayerOps.remove(original, 1)
        assertEquals(listOf("Layer 1", "Layer 4"), removed.layers.map { it.name })
        val merged = LayerOps.mergeDown(original, 1)
        assertEquals(listOf("Layer 1", "Layer 4"), merged.layers.map { it.name })
        assertEquals(base.elements + named.elements, merged.layers.first().elements)
    }

    @Test fun mergeDownRefusesBottomLayerAndBadIndex() {
        val p = page(Layer(listOf(dot(1.0))), Layer(listOf(dot(2.0))))
        assertEquals(p, LayerOps.mergeDown(p, 0))
        assertEquals(p, LayerOps.mergeDown(p, 7))
    }

    @Test fun moveElementsRelocatesAndReports() {
        val p = page(Layer(listOf(dot(1.0), dot(2.0))), Layer(emptyList()))
        val (out, refs) = LayerOps.moveElementsToLayer(p, setOf(ElementRef(0, 0)), target = 1)
        assertEquals(1, out.layers[0].elements.size)  // one left behind
        assertEquals(1, out.layers[1].elements.size)  // one moved up
        assertEquals(setOf(ElementRef(1, 0)), refs)
    }

    @Test fun labelFallsBackToLayerNumber() {
        val p = page(Layer(emptyList()), Layer(emptyList(), "Ink"))
        assertEquals("Layer 1", LayerOps.label(p, 0))
        assertEquals("Ink", LayerOps.label(p, 1))
    }

    @Test fun mixedSelectionKeepsDestinationInkInPlaceAndReportsValidReferences() {
        val source = Layer(listOf(dot(1.0), dot(2.0)), "source", mapOf("custom" to "a"))
        val target = Layer(listOf(dot(3.0), dot(4.0)), "target", mapOf("custom" to "b"))
        val other = Layer(listOf(dot(5.0)), "other", mapOf("custom" to "c"))
        val selection = setOf(ElementRef(1, 0), ElementRef(0, 1), ElementRef(0, 9))
        val (out, refs) = LayerOps.moveElementsToLayer(page(source, target, other), selection, target = 1)

        assertEquals(source.copy(elements = listOf(dot(1.0))), out.layers[0])
        assertEquals(target.copy(elements = target.elements + dot(2.0)), out.layers[1])
        assertEquals(other, out.layers[2])
        assertEquals(setOf(ElementRef(1, 0), ElementRef(1, 2)), refs)
        assertEquals(setOf(dot(3.0), dot(2.0)), SelectionOps.elementsAt(out, refs).toSet())
    }
}
