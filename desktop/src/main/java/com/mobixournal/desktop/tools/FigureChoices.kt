package com.mobixournal.desktop.tools
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.sheet.FigureShape
import com.mobixournal.render.ShapeRecognition

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.design.PenPalette

/**
 * The **figure decisions**: the width a figure is drawn at and the variant a triangle or a trapezoid takes.
 *
 * One class rather than fields spread through the settings state, because they are one subject
 * ([FigureShape]) and the page reads them together — the drag asks for the width and the variant at the
 * same instant, and neither is allowed to be the stale half of a pair. The store is written on every
 * change, so a reopened window draws the figure the last one drew.
 */
internal class FigureChoices(private val store: DesktopSettings) {

    /** The width a figure is drawn at, in points: a figure has no pressure, so it is its own answer. */
    var width by mutableStateOf(store.figureWidth)
        private set

    /** Whether freehand strokes snap to geometric primitives on lift (`figure.recognizeShapes`). */
    var recognizeShapes by mutableStateOf(store.recognizeShapes)
        private set

    /** Whether a **resting** tip snaps them instead (`figure.recognizeOnHold`). */
    var recognizeOnHold by mutableStateOf(store.recognizeOnHold)
        private set

    var recognitionSensitivity by mutableStateOf(store.recognitionSensitivity)
        private set

    var shapeCalibration by mutableStateOf(com.mobixournal.render.ShapeCalibration.decode(store.shapeCalibration))
        private set

    /** Whether newly inserted figures start with proportion lock enabled (`figure.defaultAspectLock`). */
    var defaultAspectLock by mutableStateOf(store.defaultFigureAspectLock)
        private set

    /** The one answer the sheet is handed: the two switches are exclusive, so it is never both. */
    val recognition: ShapeRecognition
        get() = when {
            recognizeShapes -> ShapeRecognition.ON_LIFT
            recognizeOnHold -> ShapeRecognition.ON_HOLD
            else -> ShapeRecognition.OFF
        }

    /** The triangle's and trapezoid's answers — the variant a drag draws, and its angles. */
    var shape by mutableStateOf(store.figureShape())
        private set

    /** The figure whose variant menu is up (`DesktopTool.TRIANGLE`, …), or null when none is. */
    var menu by mutableStateOf<DesktopTool?>(null)
        private set

    /** The figure whose angle customization dialog is active (`TRIANGLE`, `TRAPEZOID`), or null when none is. */
    var editingFigure by mutableStateOf<DesktopTool?>(null)
        private set

    /** A width the reader picked in Settings ▸ Figures, held to the palette's own range. */
    fun chooseWidth(value: Float) {
        val clamped = PenPalette.clampWidth(value)
        width = clamped
        store.figureWidth = clamped
    }

    /**
     * Pick the trigger from the page's **one** row — or none. The two stored flags are written together
     * because they are one answer: a reader who could tick both would have a stroke a hold snapped read
     * again at the lift.
     */
    fun chooseRecognition(value: ShapeRecognition) {
        recognizeShapes = value == ShapeRecognition.ON_LIFT
        recognizeOnHold = value == ShapeRecognition.ON_HOLD
        store.recognizeShapes = recognizeShapes
        store.recognizeOnHold = recognizeOnHold
    }

    fun chooseRecognitionSensitivity(value: Float) {
        val clamped = com.mobixournal.render.ShapeRecognizer.clampSensitivity(value)
        recognitionSensitivity = clamped
        store.recognitionSensitivity = clamped
    }

    fun recordCalibration(kind: com.mobixournal.render.FigureKind, accepted: Boolean) {
        val next = shapeCalibration.record(kind, accepted)
        shapeCalibration = next
        store.shapeCalibration = next.encode()
    }

    fun resetCalibration() {
        val next = shapeCalibration.reset()
        shapeCalibration = next
        store.shapeCalibration = next.encode()
    }

    /** Choose whether newly inserted figures start with proportion lock enabled. */
    fun chooseDefaultAspectLock(value: Boolean) {
        defaultAspectLock = value
        store.defaultFigureAspectLock = value
    }

    /** One figure's answer changed — the variant, an angle a scalene one is built from, or the sides. */
    fun chooseShape(value: FigureShape) {
        shape = value
        store.writeFigureShape(value)
        // The question is answered, so its menu closes — the tablet's picker does the same.
        menu = null
    }

    /** Open [tool]'s variant menu, or close the open one with null. */
    fun showMenu(tool: DesktopTool?) {
        menu = tool
    }

    /** Open [tool]'s angle customization dialog. */
    fun openDialog(tool: DesktopTool) {
        editingFigure = tool
    }

    /** Close any active figure angle customization dialog. */
    fun closeDialog() {
        editingFigure = null
    }

    /**
     * These decisions as the strips read them: one value carrying the shape, the open menu and the two
     * commands, so a slot neither reaches into this class nor keeps a second copy of a figure's answer.
     */
    val strip: FigureStrip
        get() = FigureStrip(
            shape = shape,
            menu = menu,
            onMenu = ::showMenu,
            onShape = ::chooseShape,
            editingFigure = editingFigure,
            onOpenDialog = ::openDialog,
            onCloseDialog = ::closeDialog,
        )

    /** Read both back from the store — after a settings backup has replaced it. */
    fun reload() {
        width = store.figureWidth
        shape = store.figureShape()
        recognizeShapes = store.recognizeShapes
        recognizeOnHold = store.recognizeOnHold
        recognitionSensitivity = store.recognitionSensitivity
        shapeCalibration = com.mobixournal.render.ShapeCalibration.decode(store.shapeCalibration)
        defaultAspectLock = store.defaultFigureAspectLock
        menu = null
        editingFigure = null
    }
}
