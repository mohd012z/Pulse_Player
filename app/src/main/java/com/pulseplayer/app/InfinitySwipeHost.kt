package com.pulseplayer.app

import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs

/** Page-only gesture routing. The player dock is not a child of this host. */
internal class InfinitySwipeHost(context: Context, private val navigate: (Int, Float) -> Unit) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var page = InfinityPage.MUSIC
    private var active: View? = null
    private var x = 0f
    private var y = 0f
    private var tracking = false
    private var claimed = false
    private var blocked = false
    private val preview = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 22f
        setTextColor(0xFF75E2C0.toInt())
        setBackgroundColor(0xFF10141F.toInt())
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = View.GONE
    }
    init { addView(preview, LayoutParams(-1, -1)) }

    fun activate(page: InfinityPage, view: View) {
        reset(false)
        this.page = page
        active = view
        view.background = PulseWallpaper.background(page)
    }

    private fun editableAt(v: View, rx: Int, ry: Int): Boolean {
        if (v.visibility != View.VISIBLE) return false
        if (v is EditText) return Rect().let { v.getGlobalVisibleRect(it) && it.contains(rx, ry) }
        if (v is ViewGroup) for (i in 0 until v.childCount) if (editableAt(v.getChildAt(i), rx, ry)) return true
        return false
    }
    private fun reset(animate: Boolean) {
        active?.animate()?.cancel()
        if (animate) active?.animate()?.translationX(0f)?.setDuration(140L)?.start()
        else active?.translationX = 0f
        preview.visibility = View.GONE
        tracking = false
        claimed = false
        blocked = false
    }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                reset(false)
                x = e.x; y = e.y
                tracking = x >= 24f * density && x <= width - 24f * density &&
                    !editableAt(this, e.rawX.toInt(), e.rawY.toInt())
                val handled = super.dispatchTouchEvent(e)
                return handled || tracking
            }
            MotionEvent.ACTION_MOVE -> {
                if (tracking && !blocked && e.pointerCount == 1) {
                    val dx = e.x - x
                    val dy = e.y - y
                    if (!claimed && abs(dy) > slop && abs(dy) >= abs(dx)) blocked = true
                    if (!claimed && !blocked && InfinityGesture.step(dx, dy, maxOf(slop, 20f * density)) != 0) {
                        val cancel = MotionEvent.obtain(e)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                        claimed = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (claimed) {
                        val offset = InfinityGesture.offset(dx, width.toFloat())
                        active?.translationX = offset
                        if (offset == 0f) preview.visibility = View.GONE else {
                            val destination = page.advance(if (offset < 0f) 1 else -1)
                            preview.text = destination.title
                            preview.background = PulseWallpaper.background(destination)
                            preview.translationX = if (offset < 0f) width + offset else -width + offset
                            preview.visibility = View.VISIBLE
                        }
                        return true
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (claimed) { blocked = true; return true }
                blocked = true
            }
            MotionEvent.ACTION_UP -> {
                if (claimed) {
                    val dx = e.x - x
                    val step = if (!blocked) InfinityGesture.step(dx, e.y - y, 56f * density) else 0
                    val offset = InfinityGesture.offset(dx, width.toFloat())
                    val incoming = if (step > 0) width + offset else -width + offset
                    reset(step == 0)
                    parent?.requestDisallowInterceptTouchEvent(false)
                    if (step != 0) navigate(step, incoming)
                    return true
                }
                reset(false)
            }
            MotionEvent.ACTION_CANCEL -> {
                val consumed = claimed
                reset(true)
                parent?.requestDisallowInterceptTouchEvent(false)
                if (consumed) return true
            }
        }
        if (claimed) return true
        val handled = super.dispatchTouchEvent(e)
        return handled || tracking
    }
    override fun onDetachedFromWindow() { reset(false); super.onDetachedFromWindow() }
}

