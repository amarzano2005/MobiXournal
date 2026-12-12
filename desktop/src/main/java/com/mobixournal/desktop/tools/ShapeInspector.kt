package com.mobixournal.desktop.tools

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.render.ParametricShapes

/** Translucent fill alpha applied when picking a fill colour so grid/ruling lines remain legible. */
private const val SHAPE_FILL_ALPHA = 0x40

/**
 * The parametric shape inspector body: strict 2-column geometry grid, left-aligned label
 * checkboxes, outline stroke + swatches, and fill swatches with leading `None` indicator.
 */
@Composable
internal fun ShapeBody(shape: ParametricShapeElement, commit: (Element) -> Unit) {
    val hasGeometry = if (ParametricShapes.isConic(shape)) ParametricShapes.conicFrame(shape) != null else true
    if (ParametricShapes.isConic(shape)) {
        ConicGeometrySection(shape, commit, first = true)
    } else {
        PolygonGeometrySection(shape, commit, first = true)
    }
    SectionCard(
        title = "Outline",
        first = !hasGeometry,
        trailing = {
            Box(Modifier.width(112.dp)) {
                CompactNumberField("W", shape.strokeWidth, suffix = "pt") { value ->
                    if (value in 0.5..30.0 && value != shape.strokeWidth) {
                        commit(shape.copy(strokeWidth = value))
                    }
                }
            }
        },
    ) {
        ColourRow(current = shape.strokeColor) { colour ->
            commit(shape.copy(strokeColor = colour))
        }
    }
    SectionCard(
        title = "Fill",
        trailing = {
            Text(
                text = if (shape.fillColor == null) "None" else "Tinted",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
            )
        },
    ) {
        ColourRow(
            current = shape.fillColor?.let { it or 0xFF000000.toInt() },
            showNone = true,
            onClear = { commit(shape.copy(fillColor = null)) },
        ) { colour ->
            commit(shape.copy(fillColor = colour.withAlpha(SHAPE_FILL_ALPHA)))
        }
    }
}

@Composable
private fun ConicGeometrySection(shape: ParametricShapeElement, commit: (Element) -> Unit, first: Boolean) {
    val frame = ParametricShapes.conicFrame(shape)
    if (frame != null) {
        SectionCard("Geometry", first = first) {
            InspectorPair(
                left = {
                    CompactNumberField("Rx", frame.rx, suffix = "pt") { rx ->
                        if (rx >= 4.0 && rx != frame.rx) commit(ParametricShapes.setConicRadii(shape, rxPt = rx))
                    }
                },
                right = {
                    CompactNumberField("Ry", frame.ry, suffix = "pt") { ry ->
                        if (ry >= 4.0 && ry != frame.ry) commit(ParametricShapes.setConicRadii(shape, ryPt = ry))
                    }
                },
            )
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
        InspectorPair(
            left = { Text("Side length", color = DesktopTheme.inkMuted, style = DesktopTheme.label) },
            right = { Text("Interior angle", color = DesktopTheme.inkMuted, style = DesktopTheme.label) },
        )
        for (index in shape.vertices.indices) {
            val side = ParametricShapes.sideLengthPt(shape, index)
            val angle = ParametricShapes.interiorAngleDeg(shape, index)
            InspectorPair(
                left = {
                    CompactNumberField("S${index + 1}", side, suffix = "pt") { length ->
                        if (length > 0.5 && length != side) {
                            commit(ParametricShapes.setSideLength(shape, index, length))
                        }
                    }
                },
                right = {
                    CompactNumberField("∠${index + 1}", angle, suffix = "°") { deg ->
                        if (deg in 1.0..179.0 && deg != angle) {
                            commit(ParametricShapes.setInteriorAngle(shape, index, deg))
                        }
                    }
                },
            )
        }
    }
    SectionCard("Labels") {
        InspectorPair(
            left = {
                SwitchRow("Side lengths", shape.showSideLengths) { on ->
                    commit(shape.copy(showSideLengths = on))
                }
            },
            right = {
                SwitchRow("Angles", shape.showAngles) { on ->
                    commit(shape.copy(showAngles = on))
                }
            },
        )
    }
}
