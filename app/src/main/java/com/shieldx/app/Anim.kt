package com.shieldx.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator

val SPRING = PathInterpolator(0.22f, 1.25f, 0.36f, 1f)
val SMOOTH = PathInterpolator(0.22f, 1f, 0.36f, 1f)

/** Nhấn thì lún xuống, thả ra nảy lại. */
fun View.pressable() {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setStartDelay(0).setDuration(100).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setInterpolator(SPRING).setDuration(350).start()
        }
        false
    }
}

/** Các thẻ lần lượt trượt lên. */
fun ViewGroup.stagger() {
    for (i in 0 until childCount) {
        val v = getChildAt(i)
        v.alpha = 0f
        v.translationY = context.dp(36).toFloat()
        v.animate().alpha(1f).translationY(0f).setStartDelay(minOf(i, 8) * 55L)
            .setDuration(520).setInterpolator(SPRING).start()
    }
}

/** Công tắc kiểu iOS. */
class IosSwitch(c: Context, private var on: Boolean, private val changed: (Boolean) -> Unit) : View(c) {
    private var pos = if (on) 1f else 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = true
        setOnClickListener {
            on = !on
            ValueAnimator.ofFloat(pos, if (on) 1f else 0f).apply {
                duration = 320
                interpolator = SMOOTH
                addUpdateListener { pos = it.animatedValue as Float; invalidate() }
                start()
            }
            contentDescription = if (on) "Đang bật" else "Đang tắt"
            changed(on)
        }
        contentDescription = if (on) "Đang bật" else "Đang tắt"
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(context.dp(52), context.dp(32))

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.color = C.TRACK
        cv.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, p)
        p.color = C.OK
        p.alpha = (pos * 255).toInt().coerceIn(0, 255)
        cv.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, p)
        p.color = Color.WHITE
        cv.drawCircle(h / 2 + (w - h) * pos, h / 2, h / 2 - context.dp(3), p)
    }
}
