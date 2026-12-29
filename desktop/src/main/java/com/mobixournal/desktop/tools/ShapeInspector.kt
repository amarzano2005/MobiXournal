package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.render.ParametricShapes

/** Calm 2-column parametric shape inspector body: Size/Geometry, Stroke, Fill+Opacity, and Labels. */
@Composable
internal fun ShapeBody(shape: ParametricShapeElement, commit: (Element) -> Unit) {
    if (ParametricShapes.isConic(shape)) {
        ConicSection(shape, commit)
    } else {
        PolygonSection(shape, commit)
    }
}

@Composable
private fun ConicSection(shape: ParametricShapeElement, commit: (Element) -> Unit) {
    val frame = ParametricShapes.conicFrame(shape)
    val locked = shape.aspectLocked
    if (frame != null) {
        SectionCard("Size", first = true) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    InspectorNumericWell("Rx", frame.rx, step = 4.0, min = 4.0) { rx ->
                        if (rx >= 4.0 && rx != frame.rx) {
                            commit(
                                if (locked) ParametricShapes.setConicRadii(shape, rxPt = rx, ryPt = rx)
                                else ParametricShapes.setConicRadii(shape, rxPt = rx),
                            )
                        }
                    }
                }
                DesktopIconButton(
                    description = if (locked) "Unlock circle aspect" else "Lock to circle",
                    size = 24.dp,
                    picked = locked,
                    tooltip = if (locked) "Unlock radii" else "Lock to circle",
                    onClick = {
                        val nextLocked = !locked
                        if (nextLocked && shape.shape == ParametricShapes.ELLIPSE) {
                            val r = (frame.rx + frame.ry) / 2.0
                            commit(ParametricShapes.setConicRadii(shape.copy(aspectLocked = true), rxPt = r, ryPt = r))
                        } else {
                            commit(shape.copy(aspectLocked = nextLocked))
                        }
                    },
                ) {
                    Canvas(Modifier.size(12.dp)) {
                        drawDesktopChromeGlyph(
                            if (locked) DesktopChromeGlyph.ASPECT_LOCK else DesktopChromeGlyph.ASPECT_UNLOCK,
                            if (locked) DesktopTheme.accent else DesktopTheme.inkMuted,
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    InspectorNumericWell("Ry", frame.ry, step = 4.0, min = 4.0) { ry ->
                        if (ry >= 4.0 && ry != frame.ry) {
                            commit(
                                if (locked) ParametricShapes.setConicRadii(shape, rxPt = ry, ryPt = ry)
                                else ParametricShapes.setConicRadii(shape, ryPt = ry),
                            )
                        }
                    }
                }
            }
        }
    }
    ShapeAppearanceSection(shape, isConic = true, commit = commit)
}

@Composable
private fun PolygonSection(shape: ParametricShapeElement, commit: (Element) -> Unit) {
    SectionCard("Geometry", first = true) {
        InspectorPair(
            left = { Text("Side length", color = DesktopTheme.inkMuted, style = DesktopTheme.label) },
            right = { Text("Interior angle", color = DesktopTheme.inkMuted, style = DesktopTheme.label) },
        )
        for (index in shape.vertices.indices) {
            val side = ParametricShapes.sideLengthPt(shape, index)
            val angle = ParametricShapes.interiorAngleDeg(shape, index)
            InspectorPair(
                left = {
                    InspectorNumericWell("S${index + 1}", side, suffix = "pt", step = 2.0, min = 0.5) { length ->
                        if (length > 0.5 && length != side) commit(ParametricShapes.setSideLength(shape, index, length))
                    }
                },
                right = {
                    InspectorNumericWell("∠${index + 1}", angle, suffix = "°", step = 1.0, min = 1.0, max = 179.0) { deg ->
                        if (deg in 1.0..179.0 && deg != angle) commit(ParametricShapes.setInteriorAngle(shape, index, deg))
                    }
                },
            )
        }
    }
    ShapeAppearanceSection(shape, isConic = false, commit = commit)
}

@Composable
private fun ShapeAppearanceSection(
    shape: ParametricShapeElement,
    isConic: Boolean,
    commit: (Element) -> Unit,
) {
    SectionCard("Stroke") {
        InspectorPair(
            left = {
                InspectorNumericWell("Width", shape.strokeWidth, suffix = "pt", step = 0.5, min = 0.2) { w ->
                    if (w > 0 && w != shape.strokeWidth) commit(shape.copy(strokeWidth = w))
                }
            },
            right = {
                InspectorColorWell(
                    current = shape.strokeColor,
                    spec = ColorSlotSpec.STROKE_WITH_STYLE,
                    lineStyle = shape.lineStyle,
                    onPickLineStyle = { style -> if (style != shape.lineStyle) commit(shape.copy(lineStyle = style)) },
                ) { colour -> commit(shape.copy(strokeColor = colour)) }
            },
        )
    }
    SectionCard("Fill") {
        InspectorColorWell(
            current = shape.fillColor,
            showNone = true,
            spec = ColorSlotSpec.SHAPE_FILL,
            onClear = { commit(shape.copy(fillColor = null)) },
        ) { colour -> commit(shape.copy(fillColor = colour)) }
    }
    SectionCard("Display") {
        if (isConic) {
            SwitchRow("Show radii", shape.showSideLengths) { on -> commit(shape.copy(showSideLengths = on)) }
        } else {
            InspectorPair(
                left = { SwitchRow("Side lengths", shape.showSideLengths) { on -> commit(shape.copy(showSideLengths = on)) } },
                right = { SwitchRow("Angles", shape.showAngles) { on -> commit(shape.copy(showAngles = on)) } },
            )
            SwitchRow("Lock aspect", shape.aspectLocked) { on -> commit(shape.copy(aspectLocked = on)) }
        }
    }
}
