package com.offline.videoeditor.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withTranslation
import com.offline.videoeditor.model.TextLayer

/**
 * 文字レイヤーの描画。プレビュー (Compose Canvas) と書き出し (BitmapOverlay) で
 * 同じコードを使うことで見た目を一致させる。
 */
object TextRenderer {

    private const val STROKE_RATIO = 0.16f

    fun pixelSize(layer: TextLayer, frameW: Int, frameH: Int): Float =
        layer.fontSize * minOf(frameW, frameH) / 1080f

    fun draw(canvas: Canvas, layer: TextLayer, frameW: Int, frameH: Int) {
        if (layer.text.isEmpty() || frameW <= 0 || frameH <= 0) return
        val sizePx = pixelSize(layer, frameW, frameH)
        val typeface = Typeface.create(Typeface.DEFAULT, if (layer.bold) Typeface.BOLD else Typeface.NORMAL)

        val fill = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx
            this.typeface = typeface
            color = layer.textColor
            style = Paint.Style.FILL
        }
        val maxWidth = (frameW * 0.94f).toInt().coerceAtLeast(1)
        val fillLayout = buildLayout(layer.text, fill, maxWidth)

        val left = layer.x * frameW - fillLayout.width / 2f
        val top = layer.y * frameH - fillLayout.height / 2f

        canvas.withTranslation(left, top) {
        if (layer.strokeEnabled) {
            val stroke = TextPaint(fill).apply {
                style = Paint.Style.STROKE
                strokeWidth = sizePx * STROKE_RATIO
                strokeJoin = Paint.Join.ROUND
                strokeMiter = 10f
                color = layer.strokeColor
            }
            buildLayout(layer.text, stroke, maxWidth).draw(this)
        }
        fillLayout.draw(this)
        }
    }

    private fun buildLayout(text: String, paint: TextPaint, maxWidth: Int): StaticLayout {
        // 行の最大幅に合わせてレイアウト幅を詰める (中央寄せ位置計算を正確にするため)
        var widest = 0f
        for (line in text.split('\n')) widest = maxOf(widest, paint.measureText(line))
        val width = minOf(maxWidth, widest.toInt() + (paint.textSize * 0.4f).toInt() + 2).coerceAtLeast(1)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(true)
            .apply { if (Build.VERSION.SDK_INT >= 28) setUseLineSpacingFromFallbacks(true) }
            .build()
    }
}
