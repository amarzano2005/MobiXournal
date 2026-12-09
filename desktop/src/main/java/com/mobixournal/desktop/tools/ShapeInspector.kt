package com.mobixournal.desktop.tools

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.render.ParametricShapes

/** Translucent fill alpha applied when picking a fill colour so grid/ruling lines remain legible. */
private const val SHAPE_FILL_ALPHA = 0x40

/**
 * The parametric shape inspector body: editable side lengths and interior angles, on-page
 * readout toggles, outline style, and optional fill colour.
 */
@Composable
internal fun ShapeBody(shape: ParametricShapeElement, commit: (Element) -> Unit) {
    // **The body's first group is the geometry**, and only when there is one: a conic with no frame draws no
    // Geometry group, so Labels becomes the first and Outline must not claim the header's line. Outline used
    // to say `first = true` while the geometry stood above it, which left two groups with no rule and one
    // rule in the middle of the panel.
    val hasGeometry = if (ParametricShapes.isConic(shape)) ParametricShapes.conicFrame(shape) != null else true
    if (ParametricShapes.isConic(shape)) {
        ConicGeometrySection(shape, commit, first = true)
    } else {
        PolygonGeometrySection(shape, commit, first = true)
    }
    SectionCard("Outline", first = !hasGeometry) {
        NumberField("width pt", shape.strokeWidth) { value ->
            if (value in 0.5..30.0 && value != shape.strokeWidth) {
                commit(shape.copy(strokeWidth = value))
            }
        }
        Field("colour") {
            ColourRow(current = shape.strokeColor) { colour ->
                commit(shape.copy(strokeColor = colour))
            }
        }
    }
    SectionCard("Fill") {
        Field("colour") {
            ColourRow(current = shape.fillColor?.let { it or 0xFF000000.toInt() }) { colour ->
                commit(shape.copy(fillColor = colour.withAlpha(SHAPE_FILL_ALPHA)))
            }
        }
        if (shape.fillColor != null) {
            InspectorButton(
                label = "None (clear fill)",
                primary = false,
                enabled = true,
                onClick = { commit(shape.copy(fillColor = null)) },
            )
        }
    }
}

@Composable
private fun ConicGeometrySection(shape: ParametricShapeElement, commit: (Element) -> Unit, first: Boolean) {
    val frame = ParametricShapes.conicFrame(shape)
    if (frame != null) {
        SectionCard("Geometry", first = first) {
            NumberField("radius x pt", frame.rx) { rx ->
                if (rx >= 4.0 && rx != frame.rx) commit(ParametricShapes.setConicRadii(shape, rxPt = rx))
            }
            NumberField("radius y pt", frame.ry) { ry ->
                if (ry >= 4.0 && ry != frame.ry) commit(ParametricShapes.setConicRadii(shape, ryPt = ry))
            }
            if (shape.shape == ParametricShapes.ELLIPSE) {
                val avgR = (frame.rx + frame.ry) / 2.0
                InspectorButton(
                    label = "Make circle",
                    primary = false,
                    enabled = true,
                    onClick = { commit(ParametricShapes.setConicRadii(shape, rxPt = avgR, ryPt = avgR)) },
                )
            }
        }
    }
    SectionCard("Labels") {
        SwitchRow("Show radii", shape.showSideLengths) { on ->
            commit(shape.copy(showSideLengths = on))
        }
    }
}

@Composable
private fun PolygonGeometrySection(shape: ParametricShapeElement, commit: (Element) -> Unit, first: Boolean) {
    SectionCard("Geometry", first = first) {
        for (index in shape.vertices.indices) {
            val side = ParametricShapes.sideLengthPt(shape, index)
            val angle = ParametricShapes.interiorAngleDeg(shape, index)
            NumberField("side ${index + 1} pt", side) { length ->
                if (length > 0.5 && length != side) {
                    commit(ParametricShapes.setSideLength(shape, index, length))
                }
            }
            NumberField("angle ${index + 1} °", angle) { deg ->
                if (deg in 1.0..179.0 && deg != angle) {
                    commit(ParametricShapes.setInteriorAngle(shape, index, deg))
                }
            }
        }
    }
    SectionCard("Labels") {
        SwitchRow("Show side lengths", shape.showSideLengths) { on ->
            commit(shape.copy(showSideLengths = on))
        }
        SwitchRow("Show angles", shape.showAngles) { on ->
            commit(shape.copy(showAngles = on))
        }
    }
}
