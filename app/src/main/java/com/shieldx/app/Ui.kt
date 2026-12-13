package com.shieldx.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

object C {
    val BG = Color.parseColor("#000000")
    val NAV = Color.parseColor("#161618")
    val CARD = Color.parseColor("#1C1C1E")
    val TRACK = Color.parseColor("#2C2C2E")
    val TEXT = Color.parseColor("#FFFFFF")
    val SUB = Color.parseColor("#8E8E93")
    val OK = Color.parseColor("#30D158")
    val WARN = Color.parseColor("#FF9F0A")
    val BAD = Color.parseColor("#FF453A")
    val INFO = Color.parseColor("#0A84FF")
}

enum class Level { OK, WARN, BAD, INFO }

fun Level.color(): Int = when (this) {
    Level.OK -> C.OK
    Level.WARN -> C.WARN
    Level.BAD -> C.BAD
    Level.INFO -> C.INFO
}

data class Check(val title: String, val detail: String, val level: Level, val penalty: Int = 0)

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.tv(t: CharSequence, size: Float = 14f, color: Int = C.TEXT, bold: Boolean = false): TextView =
    TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun Context.roundBg(color: Int, r: Int = 16) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(r).toFloat()
}

fun Context.lp(top: Int = 0, bottom: Int = 0) =
    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top); bottomMargin = dp(bottom) }

fun LinearLayout.card(block: LinearLayout.() -> Unit): LinearLayout {
    val c = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = context.roundBg(C.CARD, 22)
        setPadding(context.dp(16), context.dp(14), context.dp(16), context.dp(14))
    }
    c.block()
    addView(c, context.lp(bottom = 12))
    return c
}

fun Context.button(label: String, onClick: () -> Unit): Button = Button(this).apply {
    text = label
    isAllCaps = false
    setTextColor(C.TEXT)
    typeface = Typeface.DEFAULT_BOLD
    background = roundBg(C.INFO, 16)
    stateListAnimator = null
    setOnClickListener { onClick() }
    pressable()
}

fun Context.checkRow(ch: Check): View {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(8), 0, dp(8))
    }
    row.addView(tv("●", 14f, ch.level.color()).apply { setPadding(0, dp(1), dp(10), 0) })
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(tv(ch.title, 14f, C.TEXT, true))
    col.addView(tv(ch.detail, 12f, C.SUB))
    row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
    return row
}

class ScoreView(c: Context) : View(c) {
    var pts = 0
    var arcColor = C.OK
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var animated = true
    private var t = 1f
    private var anim: android.animation.ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animated) return
        t = 0f
        anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1100
            interpolator = SMOOTH
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(w: Int, h: Int) {
        val s = context.dp(170)
        setMeasuredDimension(s, s)
    }

    override fun onDraw(cv: Canvas) {
        val s = width.toFloat()
        val st = s * 0.09f
        val r = RectF(st, st, s - st, s - st)
        p.style = Paint.Style.STROKE
        p.strokeWidth = st
        p.strokeCap = Paint.Cap.ROUND
        p.color = C.TRACK
        cv.drawArc(r, 135f, 270f, false, p)
        p.color = arcColor
        cv.drawArc(r, 135f, 270f * pts * t / 100f, false, p)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.color = C.TEXT
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = s * 0.28f
        cv.drawText("${(pts * t).toInt()}", s / 2, s / 2 + s * 0.08f, p)
        p.typeface = Typeface.DEFAULT
        p.color = C.SUB
        p.textSize = s * 0.08f
        cv.drawText("/ 100 điểm", s / 2, s / 2 + s * 0.22f, p)
    }
}
