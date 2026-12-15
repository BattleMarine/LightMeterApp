package com.lightmeter.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

internal class SpotOverlay(context: Context) : FrameLayout(context) {
    var onSpot: (SpotRegion) -> Unit = {}
    var spotSize = SpotSize.MEDIUM
        set(value) {
            if (value == field) return
            field = value
            spot?.let { selectAt(it.x, it.y) }
        }
    private val density = resources.displayMetrics.density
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
        spot?.let { selectAt(it.x, it.y) }
    }

    override fun dispatchDraw(canvas: Canvas) {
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
