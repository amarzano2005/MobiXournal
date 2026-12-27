/**
 * Live angular detent guides drawn on the Android canvas while [HoldSnap] adjusts a snapped
 * figure past dwell slop (`ShapeAdjuster.adjustWithGuide`).
 */
package com.mobixournal.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF

internal fun DrawingSurfaceView.drawShapeSnapGuide(canvas: Canvas, box: PageBox, guide: ShapeSnapGuide) {
    val density = resources.displayMetrics.density
    val x1 = box.toViewX(guide.x1, scrollX)
    val y1 = box.toViewY(guide.y1, scrollY)
    val x2 = box.toViewX(guide.x2, scrollX)
    val y2 = box.toViewY(guide.y2, scrollY)

    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = chrome.selectionStroke.color
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
        alpha = 200
    }
    canvas.drawLine(x1, y1, x2, y2, linePaint)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11f * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val textW = textPaint.measureText(guide.label)
    val padH = 6f * density
    val padV = 3f * density
    val fm = textPaint.fontMetrics
    val textH = fm.descent - fm.ascent
    val pillW = textW + padH * 2f
    val pillH = textH + padV * 2f
    val cx = x2
    val cy = y2 - pillH - 8f * density
    val rect = RectF(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = chrome.selectionStroke.color
        style = Paint.Style.FILL
        alpha = 230
    }
    val radius = pillH / 2f
    canvas.drawRoundRect(rect, radius, radius, bgPaint)
    val baseline = cy - (fm.ascent + fm.descent) / 2f
    canvas.drawText(guide.label, cx, baseline, textPaint)
}
