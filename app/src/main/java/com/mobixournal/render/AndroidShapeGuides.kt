/**
 * Live angular detent and context snap guides drawn on the Android canvas while [HoldSnap] adjusts
 * a snapped figure past dwell slop (`ShapeAdjuster.adjustWithGuide`).
 *
 * Reuses static [Paint]/[RectF] instances to avoid per-frame allocations and anchors the badge at
 * [ShapeSnapGuide.badgeX] / [ShapeSnapGuide.badgeY] so it stays glued to the active line tip
 * rather than jumping onto a distant reference segment.
 */
package com.mobixournal.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF

private val guideLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
}
private val guideBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
}
private val guideTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    textAlign = Paint.Align.CENTER
    isFakeBoldText = true
}
private val guidePillRect = RectF()
private var cachedDashDensity = -1f
private var cachedDashEffect: DashPathEffect? = null

internal fun DrawingSurfaceView.drawShapeSnapGuide(canvas: Canvas, box: PageBox, guide: ShapeSnapGuide) {
    val density = resources.displayMetrics.density
    val x1 = box.toViewX(guide.x1, scrollX)
    val y1 = box.toViewY(guide.y1, scrollY)
    val x2 = box.toViewX(guide.x2, scrollX)
    val y2 = box.toViewY(guide.y2, scrollY)
    val bx = box.toViewX(guide.badgeX, scrollX)
    val by = box.toViewY(guide.badgeY, scrollY)

    if (cachedDashDensity != density || cachedDashEffect == null) {
        cachedDashDensity = density
        cachedDashEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
    }
    guideLinePaint.color = chrome.selectionStroke.color
    guideLinePaint.strokeWidth = 1.5f * density
    guideLinePaint.pathEffect = cachedDashEffect
    guideLinePaint.alpha = 200
    canvas.drawLine(x1, y1, x2, y2, guideLinePaint)

    guideTextPaint.textSize = 11f * density
    val textW = guideTextPaint.measureText(guide.label)
    val padH = 7f * density
    val padV = 3.5f * density
    val fm = guideTextPaint.fontMetrics
    val textH = fm.descent - fm.ascent
    val pillW = textW + padH * 2f
    val pillH = textH + padV * 2f
    val margin = 6f * density
    val cx = bx.coerceIn(margin + pillW / 2f, (width - margin - pillW / 2f).coerceAtLeast(margin + pillW / 2f))
    val cy = (by - pillH - 8f * density).coerceIn(margin + pillH / 2f, (height - margin - pillH / 2f).coerceAtLeast(margin + pillH / 2f))
    guidePillRect.set(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f)

    guideBgPaint.color = chrome.selectionStroke.color
    guideBgPaint.alpha = 232
    val radius = pillH / 2f
    canvas.drawRoundRect(guidePillRect, radius, radius, guideBgPaint)
    val baseline = cy - (fm.ascent + fm.descent) / 2f
    canvas.drawText(guide.label, cx, baseline, guideTextPaint)
}
