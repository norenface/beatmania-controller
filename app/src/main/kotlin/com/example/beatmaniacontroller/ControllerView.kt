package com.example.beatmaniacontroller

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class ControllerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    // 0-6 = KEY 1-7, 7 = SCRATCH
    var onAreaPressed: ((index: Int) -> Unit)? = null

    private val keyRects = Array(7) { RectF() }
    private var scratchCx = 0f
    private var scratchCy = 0f
    private var scratchR = 0f

    private val pressed = BooleanArray(8)

    // white keys: 0,2,4,6 / black keys: 1,3,5
    private val isWhite = booleanArrayOf(true, false, true, false, true, false, true)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    // ---- colors ----
    private val colBg        = Color.parseColor("#0d0d1a")
    private val colWhiteKey  = Color.parseColor("#dde4ff")
    private val colBlackKey  = Color.parseColor("#1a1a3a")
    private val colWhiteHit  = Color.parseColor("#ffe066")
    private val colBlackHit  = Color.parseColor("#5c6bc0")
    private val colScratch   = Color.parseColor("#1e2050")
    private val colScratchRing = Color.parseColor("#3f51b5")
    private val colScratchHit = Color.parseColor("#ff4081")
    private val colKeyBorder = Color.parseColor("#303060")

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val scratchArea = w * 0.32f
        scratchR  = (h * 0.40f).coerceAtMost(scratchArea * 0.46f)
        scratchCx = scratchArea / 2f
        scratchCy = h / 2f

        val keysLeft  = scratchArea + w * 0.015f
        val keysRight = w - w * 0.01f
        val keyW      = (keysRight - keysLeft) / 7f
        val keyTop    = h * 0.06f
        val keyBot    = h * 0.94f
        for (i in 0..6) {
            keyRects[i].set(keysLeft + i * keyW, keyTop, keysLeft + (i + 1) * keyW, keyBot)
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(colBg)
        drawScratch(canvas)
        drawKeys(canvas)
    }

    private fun drawScratch(canvas: Canvas) {
        // outer disc
        paint.color = if (pressed[7]) colScratchHit else colScratch
        canvas.drawCircle(scratchCx, scratchCy, scratchR, paint)

        // concentric rings for texture
        paint.color = colScratchRing
        paint.style = Paint.Style.STROKE
        val ringCount = 5
        for (i in 1..ringCount) {
            paint.strokeWidth = if (i % 2 == 0) 3f else 1.5f
            canvas.drawCircle(scratchCx, scratchCy, scratchR * i / (ringCount + 1), paint)
        }
        paint.style = Paint.Style.FILL

        // border ring
        paint.color = if (pressed[7]) colScratchHit else colScratchRing
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        canvas.drawCircle(scratchCx, scratchCy, scratchR, paint)
        paint.style = Paint.Style.FILL

        // label
        textPaint.color = if (pressed[7]) Color.WHITE else Color.parseColor("#8899cc")
        textPaint.textSize = scratchR * 0.22f
        canvas.drawText("SCRATCH", scratchCx, scratchCy - scratchR * 0.06f, textPaint)
        textPaint.textSize = scratchR * 0.14f
        canvas.drawText("◀  ▶", scratchCx, scratchCy + scratchR * 0.18f, textPaint)
    }

    private fun drawKeys(canvas: Canvas) {
        for (i in 0..6) {
            val r = keyRects[i]
            val white = isWhite[i]
            val hit = pressed[i]

            val gap = r.width() * 0.06f
            val left  = r.left + gap
            val right = r.right - gap

            // fill
            paint.color = when {
                hit && white -> colWhiteHit
                hit && !white -> colBlackHit
                white -> colWhiteKey
                else -> colBlackKey
            }
            canvas.drawRoundRect(left, r.top, right, r.bottom, 10f, 10f, paint)

            // border
            paint.color = colKeyBorder
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            canvas.drawRoundRect(left, r.top, right, r.bottom, 10f, 10f, paint)
            paint.style = Paint.Style.FILL

            // key number
            textPaint.textSize = r.height() * 0.13f
            textPaint.color = if (white) Color.parseColor("#222244") else Color.parseColor("#9999cc")
            canvas.drawText("${i + 1}", r.centerX(), r.bottom - r.height() * 0.06f, textPaint)

            // KEY label
            textPaint.textSize = r.height() * 0.07f
            textPaint.color = if (white) Color.parseColor("#556688") else Color.parseColor("#556688")
            canvas.drawText("KEY", r.centerX(), r.top + r.height() * 0.10f, textPaint)
        }
    }

    // ---- touch ----

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                firePress(event.getX(idx), event.getY(idx))
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_POINTER_UP -> {
                val liftIdx = event.actionIndex
                pressed.fill(false)
                for (p in 0 until event.pointerCount) {
                    if (p != liftIdx) markPressed(event.getX(p), event.getY(p))
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed.fill(false)
                invalidate()
            }
        }
        return true
    }

    private fun firePress(x: Float, y: Float) {
        val area = hitArea(x, y) ?: return
        if (!pressed[area]) {
            pressed[area] = true
            onAreaPressed?.invoke(area)
            invalidate()
        }
    }

    private fun markPressed(x: Float, y: Float) {
        val area = hitArea(x, y) ?: return
        pressed[area] = true
    }

    private fun hitArea(x: Float, y: Float): Int? {
        val dx = x - scratchCx
        val dy = y - scratchCy
        if (dx * dx + dy * dy <= scratchR * scratchR) return 7
        for (i in 0..6) {
            if (keyRects[i].contains(x, y)) return i
        }
        return null
    }
}
