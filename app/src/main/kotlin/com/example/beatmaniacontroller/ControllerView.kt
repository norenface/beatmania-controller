package com.example.beatmaniacontroller

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class ControllerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    // index 0-6 = KEY 1-7, 7 = scratch disc tap
    var onAreaPressed: ((index: Int) -> Unit)? = null
    // velocity in rad/s; positive=forward, negative=backward
    var onScratchUpdate: ((velocity: Float) -> Unit)? = null
    var onScratchEnd: (() -> Unit)? = null

    private val keyRects = Array(7) { RectF() }
    private var scratchCx = 0f
    private var scratchCy = 0f
    private var scratchR  = 0f

    // visual pressed state
    private val pressed = BooleanArray(8)

    // scratch tracking
    private var scratchPointerId = -1
    private var scratchPrevX = 0f
    private var scratchPrevY = 0f
    private var scratchLastMs = 0L
    private var scratchRotDeg = 0f     // cumulative rotation (degrees) for drawing
    private var smoothVelocity = 0f

    private val stopHandler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable {
        smoothVelocity = 0f
        onScratchUpdate?.invoke(0f)
    }

    private val isWhite = booleanArrayOf(true, false, true, false, true, false, true)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private val colBg          = Color.parseColor("#0d0d1a")
    private val colWhiteKey    = Color.parseColor("#dde4ff")
    private val colBlackKey    = Color.parseColor("#1a1a3a")
    private val colWhiteHit    = Color.parseColor("#ffe066")
    private val colBlackHit    = Color.parseColor("#5c6bc0")
    private val colDisc        = Color.parseColor("#1a1e50")
    private val colDiscRing    = Color.parseColor("#3f51b5")
    private val colDiscHit     = Color.parseColor("#ff4081")
    private val colKeyBorder   = Color.parseColor("#303060")

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val discArea = w * 0.32f
        scratchR  = (h * 0.40f).coerceAtMost(discArea * 0.46f)
        scratchCx = discArea / 2f
        scratchCy = h / 2f

        val keysL = discArea + w * 0.015f
        val keysR = w - w * 0.01f
        val keyW  = (keysR - keysL) / 7f
        for (i in 0..6) {
            keyRects[i].set(keysL + i * keyW, h * 0.06f, keysL + (i+1) * keyW, h * 0.94f)
        }
    }

    // ---- draw ----------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(colBg)
        drawDisc(canvas)
        drawKeys(canvas)
    }

    private fun drawDisc(canvas: Canvas) {
        // static outer disc
        paint.color = colDisc
        canvas.drawCircle(scratchCx, scratchCy, scratchR, paint)

        // --- rotating layer ---
        canvas.save()
        canvas.rotate(scratchRotDeg, scratchCx, scratchCy)

        paint.style = Paint.Style.STROKE
        paint.color = colDiscRing
        val numGrooves = 7
        for (i in 1..numGrooves) {
            paint.strokeWidth = if (i % 2 == 0) 2.5f else 1.2f
            canvas.drawCircle(scratchCx, scratchCy, scratchR * i / (numGrooves + 1), paint)
        }

        // position dot (shows rotation clearly)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(scratchCx + scratchR * 0.58f, scratchCy, scratchR * 0.045f, paint)

        // inner label disc
        paint.color = Color.parseColor("#252858")
        canvas.drawCircle(scratchCx, scratchCy, scratchR * 0.28f, paint)

        canvas.restore()
        paint.style = Paint.Style.FILL

        // center hole
        paint.color = colBg
        canvas.drawCircle(scratchCx, scratchCy, scratchR * 0.065f, paint)

        // outer border (glows when hit)
        paint.color = if (pressed[7]) colDiscHit else colDiscRing
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (pressed[7]) 5f else 3f
        canvas.drawCircle(scratchCx, scratchCy, scratchR, paint)
        paint.style = Paint.Style.FILL

        // static label below disc
        textPaint.textSize = scratchR * 0.16f
        textPaint.color = if (pressed[7]) colDiscHit else Color.parseColor("#7788bb")
        canvas.drawText("SCRATCH", scratchCx, scratchCy + scratchR * 1.18f, textPaint)
    }

    private fun drawKeys(canvas: Canvas) {
        for (i in 0..6) {
            val r = keyRects[i]
            val white = isWhite[i]
            val hit = pressed[i]

            val gap = r.width() * 0.06f
            paint.color = when {
                hit && white  -> colWhiteHit
                hit && !white -> colBlackHit
                white         -> colWhiteKey
                else          -> colBlackKey
            }
            canvas.drawRoundRect(r.left+gap, r.top, r.right-gap, r.bottom, 10f, 10f, paint)

            paint.color = colKeyBorder
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
            canvas.drawRoundRect(r.left+gap, r.top, r.right-gap, r.bottom, 10f, 10f, paint)
            paint.style = Paint.Style.FILL

            textPaint.textSize = r.height() * 0.13f
            textPaint.color = if (white) Color.parseColor("#222244") else Color.parseColor("#9999cc")
            canvas.drawText("${i+1}", r.centerX(), r.bottom - r.height() * 0.06f, textPaint)

            textPaint.textSize = r.height() * 0.07f
            textPaint.color = Color.parseColor("#556688")
            canvas.drawText("KEY", r.centerX(), r.top + r.height() * 0.10f, textPaint)
        }
    }

    // ---- touch ---------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val x = event.getX(idx); val y = event.getY(idx)
                val pid = event.getPointerId(idx)
                if (onDisc(x, y)) {
                    scratchPointerId = pid
                    scratchPrevX = x; scratchPrevY = y
                    scratchLastMs = System.currentTimeMillis()
                    smoothVelocity = 0f
                    pressed[7] = true
                    onAreaPressed?.invoke(7)
                    invalidate()
                } else {
                    keyAt(x, y)?.let { ki ->
                        if (!pressed[ki]) {
                            pressed[ki] = true
                            onAreaPressed?.invoke(ki)
                            invalidate()
                        }
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                for (p in 0 until event.pointerCount) {
                    if (event.getPointerId(p) == scratchPointerId) {
                        moveScratch(event.getX(p), event.getY(p))
                    }
                }
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_POINTER_UP -> {
                val liftIdx = event.actionIndex
                val pid = event.getPointerId(liftIdx)
                if (pid == scratchPointerId) {
                    scratchPointerId = -1
                    pressed[7] = false
                    smoothVelocity = 0f
                    stopHandler.removeCallbacks(stopRunnable)
                    onScratchEnd?.invoke()
                    invalidate()
                } else {
                    // rebuild pressed state from remaining pointers
                    pressed.fill(false)
                    if (scratchPointerId != -1) pressed[7] = true
                    for (p in 0 until event.pointerCount) {
                        if (p != liftIdx && event.getPointerId(p) != scratchPointerId) {
                            keyAt(event.getX(p), event.getY(p))?.let { pressed[it] = true }
                        }
                    }
                    invalidate()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                pressed.fill(false)
                scratchPointerId = -1
                smoothVelocity = 0f
                stopHandler.removeCallbacks(stopRunnable)
                onScratchEnd?.invoke()
                invalidate()
            }
        }
        return true
    }

    private fun moveScratch(x: Float, y: Float) {
        val now = System.currentTimeMillis()
        val dt = (now - scratchLastMs) / 1000f
        if (dt < 0.004f) return

        val prevAngle = atan2(scratchPrevY - scratchCy, scratchPrevX - scratchCx)
        val currAngle = atan2(y - scratchCy, x - scratchCx)
        var delta = currAngle - prevAngle
        if (delta >  PI.toFloat()) delta -= (2 * PI).toFloat()
        if (delta < -PI.toFloat()) delta += (2 * PI).toFloat()

        val rawVelocity = delta / dt
        // low-pass smooth
        smoothVelocity = 0.35f * rawVelocity + 0.65f * smoothVelocity

        scratchRotDeg += Math.toDegrees(delta.toDouble()).toFloat()
        scratchPrevX = x; scratchPrevY = y; scratchLastMs = now

        stopHandler.removeCallbacks(stopRunnable)
        stopHandler.postDelayed(stopRunnable, 80)

        onScratchUpdate?.invoke(smoothVelocity)
        invalidate()
    }

    private fun onDisc(x: Float, y: Float): Boolean {
        val dx = x - scratchCx; val dy = y - scratchCy
        return dx*dx + dy*dy <= scratchR*scratchR
    }

    private fun keyAt(x: Float, y: Float): Int? {
        for (i in 0..6) if (keyRects[i].contains(x, y)) return i
        return null
    }
}
