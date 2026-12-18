package com.lightmeter.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.TypedValue
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

internal class SpotOverlay(context: Context) : FrameLayout(context) {
    var onSpot: (SpotRegion) -> Unit = {}
    var onGuideChanged: () -> Unit = {}
    var guideBounds: GuideBounds? = null
        private set
    var frameGuide = FrameGuide.OFF
        set(value) {
            if (field == value) return
            field = value
            updateGuide()
        }
    var spotSize = SpotSize.MEDIUM
        set(value) {
            if (value == field) return
            field = value
            spot?.let { selectAt(it.x, it.y) }
        }
    private val density = resources.displayMetrics.density
    val footerMargin = (8 * density).toInt()
    val footerContentHeight = (48 * density).toInt()
    private val footerClearance = footerContentHeight + 2 * footerMargin
    private val ratioPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.RIGHT
        color = 0xE6FFFFFF.toInt()
        setShadowLayer(1.5f * density, 0f, 0.5f * density, 0xDD000000.toInt())
    }
    private val corners = Path()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var tapping = false
    var spot: SpotRegion? = null
        set(value) {
            field = value
            invalidate()
        }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = context.getString(R.string.spot_action)
    }

    // A diagnostic ScrollView may handle the gesture. Observe taps in the
    // preview's coordinate space without stealing the child's scrolling.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                tapping = true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> tapping = false
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) tapping = false
            }
        }
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && tapping) performClick()
        return handled
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (event.actionMasked == MotionEvent.ACTION_UP && tapping) performClick()
        return true
    }

    override fun performClick(): Boolean {
        if (!isEnabled || width <= 0 || height <= 0) return false
        super.performClick()
        val x = if (tapping) downX.toDouble() / width else 0.5
        val y = if (tapping) downY.toDouble() / height else 0.5
        tapping = false
        selectAt(x, y)
        return true
    }

    fun selectAt(x: Double, y: Double) {
        if (width > 0 && height > 0) onSpot(SpotRegion.inView(x, y, width, height, spotSize))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        updateGuide()
        spot?.let { selectAt(it.x, it.y) }
    }

    private fun updateGuide() {
        val bounds = frameGuide.bounds(width, height, footerClearance)
        corners.rewind()
        if (bounds != null) {
            val x = (width * bounds.insetX).toFloat()
            val y = (height * bounds.insetY).toFloat()
            val bottom = (height * (1 - bounds.bottomInset)).toFloat()
            val length = minOf(24f * density, 0.12f * minOf(width - 2 * x, bottom - y))
            fun corner(cx: Float, cy: Float, dx: Float, dy: Float) {
                corners.moveTo(cx + dx, cy)
                corners.lineTo(cx, cy)
                corners.lineTo(cx, cy + dy)
            }
            corner(x, y, length, length)
            corner(width - x, y, -length, length)
            corner(x, bottom, length, -length)
            corner(width - x, bottom, -length, -length)
        }
        invalidate()
        if (guideBounds != bounds) {
            guideBounds = bounds
            onGuideChanged()
        }
    }

    private fun drawRatio(canvas: Canvas, bounds: GuideBounds) {
        val right = width - (width * bounds.insetX).toFloat()
        val bottom = (height * (1 - bounds.bottomInset)).toFloat()
        val gap = 5f * density
        val limit = height - footerClearance - gap
        val textHeight = ratioPaint.descent() - ratioPaint.ascent()
        val below = bottom + gap + textHeight <= limit
        val y = if (below) bottom + gap else minOf(bottom - gap, limit) - textHeight
        var x = if (below) right else right - gap
        val text = frameGuide.ratioText
        // Keep the spot reticle clear when the user taps near the caption.
        spot?.let { region ->
            val radius = (region.rx * width).toFloat() + gap
            val cx = (region.x * width).toFloat()
            val cy = (region.y * height).toFloat()
            if (x > cx - radius && x - ratioPaint.measureText(text) < cx + radius &&
                y < cy + radius && y + textHeight > cy - radius) {
                x = cx - radius
            }
        }
        if (y >= 0 && x >= ratioPaint.measureText(text)) {
            canvas.drawText(text, x, y - ratioPaint.ascent(), ratioPaint)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        guideBounds?.let { bounds ->
            stroke.color = 0x88000000.toInt()
            stroke.strokeWidth = 3f * density
            canvas.drawPath(corners, stroke)
            stroke.color = 0xE6FFFFFF.toInt()
            stroke.strokeWidth = 1.75f * density
            canvas.drawPath(corners, stroke)
            drawRatio(canvas, bounds)
        }
        super.dispatchDraw(canvas)
        val region = spot ?: return
        val x = (region.x * width).toFloat()
        val y = (region.y * height).toFloat()
        val radius = (region.rx * width).toFloat()
        val arm = minOf(5f * density, radius * 0.35f)
        fun drawReticle(color: Int, thickness: Float) {
            stroke.color = color
            stroke.strokeWidth = thickness * density
            canvas.drawCircle(x, y, radius, stroke)
            canvas.drawLine(x - arm, y, x + arm, y, stroke)
            canvas.drawLine(x, y - arm, x, y + arm, stroke)
        }
        drawReticle(0x99000000.toInt(), 2.5f)
        drawReticle(Color.WHITE, 1.25f)
    }
}
