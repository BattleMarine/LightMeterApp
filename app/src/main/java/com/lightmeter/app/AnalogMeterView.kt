package com.lightmeter.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.withSave

/** The scale is always in thirds, independent of the selected card preset. */
class AnalogMeterView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val labels = arrayOf("\u22123", "\u22122", "\u22121", "0", "+1", "+2", "+3")
    private val major = Color.rgb(248, 248, 243)
    private val minor = Color.rgb(164, 170, 168)
    private val accent = Color.rgb(255, 104, 68)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
            .coerceAtMost(18f * density)
    }
    private val pointer = Path().apply {
        moveTo(-5f * density, 0f)
        lineTo(5f * density, 0f)
        lineTo(0f, 7f * density)
        close()
    }
    private var offset: Double? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = context.getString(R.string.meter_no_reading)
        setBackgroundColor(context.getColor(R.color.meter_background))
    }

    fun setOffset(stops: Double?) {
        val value = stops?.takeIf { it.isFinite() }
        if (offset == value) return
        offset = value
        contentDescription = when {
            value == null -> context.getString(R.string.meter_no_reading)
            value < -3.0 -> context.getString(R.string.meter_below_range)
            value > 3.0 -> context.getString(R.string.meter_above_range)
            else -> context.getString(R.string.meter_offset, value)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val compact = height < 64f * density
        val center = width / 2f
        val step = (center - (if (compact) 20 else 26) * density) / 3f
        val bottom = (if (compact) 31 else 34) * density
        val baseline = bottom + 13f * density - (paint.ascent() + paint.descent()) / 2f
        val value = offset
        for (third in -9..9) {
            val x = center + third * step / 3f
            val whole = third % 3 == 0
            val zero = third == 0
            paint.color = when {
                zero && value != null -> accent
                whole -> major
                else -> minor
            }
            paint.strokeWidth = (if (zero) 2f else if (whole) 1.6f else 1.2f) * density
            val length = (if (zero) 17 else if (whole) 14 else 7) * density
            canvas.drawLine(x, bottom - length, x, bottom, paint)
            if (whole) canvas.drawText(labels[third / 3 + 3], x, baseline, paint)
        }

        if (value == null) return
        paint.color = accent
        val x = center + value.coerceIn(-3.0, 3.0).toFloat() * step
        val unit = density
        canvas.withSave {
            if (value in -3.0..3.0) {
                translate(x, bottom - 27f * unit)
            } else {
                // An outward arrow is distinct from a reading of exactly +/-3.
                val direction = if (value > 0) 1f else -1f
                translate(x + direction * 6f * unit, bottom - 7f * unit)
                rotate(-90f * direction)
            }
            drawPath(pointer, paint)
        }
    }
}
