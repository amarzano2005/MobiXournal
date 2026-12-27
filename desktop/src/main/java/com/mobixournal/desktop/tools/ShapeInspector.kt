package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.XoppColor.withAlpha
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.render.ParametricShapes
import kotlin.math.abs

private const val SHAPE_FILL_ALPHA = 0x40

/** Calm 2-column parametric shape inspector body: Size/Geometry, Appearance, and Labels. */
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
    var locked by remember(shape.id) {
        mutableStateOf(frame != null && abs(frame.rx - frame.ry) < 0.5)
    }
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
                        locked = !locked
                        if (locked && shape.shape == ParametricShapes.ELLIPSE) {
                            val r = (frame.rx + frame.ry) / 2.0
                            commit(ParametricShapes.setConicRadii(shape, rxPt = r, ryPt = r))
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
    SectionCard("Appearance") {
        InspectorPair(
            left = {
                InspectorColorWell(
                    current = shape.fillColor?.let { it or 0xFF000000.toInt() },
                    showNone = true,
                    onClear = { commit(shape.copy(fillColor = null)) },
                ) { colour -> commit(shape.copy(fillColor = colour.withAlpha(SHAPE_FILL_ALPHA))) }
            },
            right = {
                SwitchRow("Show radii", shape.showSideLengths) { on ->
                    commit(shape.copy(showSideLengths = on))
                }
            },
        )
    }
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
                        if (length > 0.5 && length != side) {
                            commit(ParametricShapes.setSideLength(shape, index, length))
                        }
                    }
                },
                right = {
                    InspectorNumericWell("∠${index + 1}", angle, suffix = "°", step = 1.0, min = 1.0, max = 179.0) { deg ->
                        if (deg in 1.0..179.0 && deg != angle) {
                            commit(ParametricShapes.setInteriorAngle(shape, index, deg))
                        }
                    }
                },
            )
        }
    }
    SectionCard("Appearance") {
        InspectorColorWell(
            current = shape.fillColor?.let { it or 0xFF000000.toInt() },
            showNone = true,
            onClear = { commit(shape.copy(fillColor = null)) },
        ) { colour -> commit(shape.copy(fillColor = colour.withAlpha(SHAPE_FILL_ALPHA))) }
        InspectorPair(
            left = { SwitchRow("Side lengths", shape.showSideLengths) { on -> commit(shape.copy(showSideLengths = on)) } },
            right = { SwitchRow("Angles", shape.showAngles) { on -> commit(shape.copy(showAngles = on)) } },
        )
    }
}
