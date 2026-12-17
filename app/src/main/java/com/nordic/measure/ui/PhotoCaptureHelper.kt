package com.nordic.measure.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.nordic.measure.domain.MeasureAnchorPoint
import com.nordic.measure.domain.MeasurementMath
import com.nordic.measure.domain.MeasurementMode
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.domain.ScreenSegment

object PhotoCaptureHelper {

    fun saveAnnotatedMeasurement(
        context: Context,
        cameraBitmap: Bitmap,
        anchors: List<MeasureAnchorPoint>,
        mode: MeasurementMode,
        unit: MeasurementUnit,
        totalSummary: String?,
        /** Rectangle / box outline already projected to the screen (drawn instead of the point chain). */
        shapeSegments: List<ScreenSegment> = emptyList(),
        /** Length calibration factor applied to the labels. */
        lengthScale: Float = 1f
    ): Uri? {
        val annotated = cameraBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(annotated)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F6F7F4")
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
        }
        val dotOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F6F7F4")
        }
        val dotInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2D6A4F")
        }
        val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D9141918")
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F6F7F4")
            textSize = 36f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        shapeSegments.forEach { seg ->
            canvas.drawLine(seg.startX, seg.startY, seg.endX, seg.endY, linePaint)
        }

        for (i in 0 until (if (shapeSegments.isEmpty()) anchors.size - 1 else 0)) {
            val a = anchors[i]
            val b = anchors[i + 1]
            if (a.screenPos.isVisible && b.screenPos.isVisible) {
                canvas.drawLine(a.screenPos.x, a.screenPos.y, b.screenPos.x, b.screenPos.y, linePaint)

                val dist = if (mode == MeasurementMode.HEIGHT) {
                    MeasurementMath.verticalDistance(a.worldPos, b.worldPos)
                } else {
                    MeasurementMath.distance3D(a.worldPos, b.worldPos)
                }
                val label = unit.formatDistance(dist * lengthScale)
                val mx = (a.screenPos.x + b.screenPos.x) / 2f
                val my = (a.screenPos.y + b.screenPos.y) / 2f
                val textWidth = textPaint.measureText(label)
                val rect = RectF(mx - textWidth / 2f - 24f, my - 34f, mx + textWidth / 2f + 24f, my + 18f)
                canvas.drawRoundRect(rect, 26f, 26f, pillBgPaint)
                canvas.drawText(label, mx, my + 4f, textPaint)
            }
        }

        anchors.forEach { pt ->
            if (pt.screenPos.isVisible) {
                canvas.drawCircle(pt.screenPos.x, pt.screenPos.y, 16f, dotOuterPaint)
                canvas.drawCircle(pt.screenPos.x, pt.screenPos.y, 9f, dotInnerPaint)
            }
        }

        if (totalSummary != null) {
            val summaryWidth = textPaint.measureText(totalSummary)
            val cx = annotated.width / 2f
            val rect = RectF(cx - summaryWidth / 2f - 36f, 72f, cx + summaryWidth / 2f + 36f, 144f)
            pillBgPaint.color = Color.parseColor("#EB2D6A4F")
            canvas.drawRoundRect(rect, 36f, 36f, pillBgPaint)
            canvas.drawText(totalSummary, cx, 120f, textPaint)
        }

        val filename = "Matt_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Matt")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: run {
            annotated.recycle()
            return null
        }
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                annotated.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            null
        } finally {
            annotated.recycle()
        }
    }
}
