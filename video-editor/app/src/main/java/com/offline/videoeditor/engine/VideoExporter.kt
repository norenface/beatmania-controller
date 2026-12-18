package com.offline.videoeditor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.core.graphics.createBitmap
import com.offline.videoeditor.model.Clip
import com.offline.videoeditor.model.CropRect
import com.offline.videoeditor.model.Segment
import com.offline.videoeditor.model.TextLayer
import com.offline.videoeditor.model.allSegments
import java.io.File

/**
 * Media3 Transformer による端末内書き出し。
 * - 各クリップを速度区間ごとの [Segment] に分割し、1 本の EditedMediaItemSequence として順に結合
 * - トリム: MediaItem.ClippingConfiguration
 * - 速度: EditedMediaItem.Builder.setSpeed (映像・音声とも)
 * - 切り抜き: Crop + Presentation (出力サイズへ拡大)
 * - 文字: Composition 全体に OverlayEffect(BitmapOverlay) を適用して焼き込み (出力タイムライン基準)
 */
@UnstableApi
class VideoExporter(context: Context) {

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null
    private val progressHolder = ProgressHolder()

    val isRunning: Boolean get() = transformer != null

    /** メインスレッドから呼ぶこと。 */
    fun start(
        clips: List<Clip>,
        textLayers: List<TextLayer>,
        outputWidth: Int,
        outputHeight: Int,
        outputFile: File,
        onProgress: (Int) -> Unit,
        onFinished: (Throwable?) -> Unit,
    ) {
        check(transformer == null) { "書き出し中です" }
        val segments = clips.allSegments()
        require(segments.isNotEmpty()) { "書き出す動画がありません" }

        val items = segments.map { buildItem(it, outputWidth, outputHeight) }
        // 映像+音声の 2 トラックで出力。音声の無いクリップには無音が自動で補われる
        val sequence = EditedMediaItemSequence.withAudioAndVideoFrom(items)

        val compositionVideoEffects = mutableListOf<Effect>()
        val visibleLayers = textLayers.filter { it.text.isNotBlank() && it.endMs > it.startMs }
        if (visibleLayers.isNotEmpty()) {
            val overlays: List<TextureOverlay> = listOf(TextLayersOverlay(visibleLayers, outputWidth, outputHeight))
            compositionVideoEffects += OverlayEffect(overlays)
        }

        val composition = Composition.Builder(sequence)
            .setEffects(Effects(emptyList(), compositionVideoEffects))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val t = Transformer.Builder(appContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    finish()
                    onProgress(100)
                    onFinished(null)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    finish()
                    onFinished(exportException)
                }
            })
            .build()
        transformer = t
        t.start(composition, outputFile.absolutePath)

        val poll = object : Runnable {
            override fun run() {
                val current = transformer ?: return
                if (current.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(progressHolder.progress.coerceIn(0, 99))
                }
                handler.postDelayed(this, 250)
            }
        }
        handler.post(poll)
    }

    fun cancel() {
        transformer?.cancel()
        finish()
    }

    private fun finish() {
        transformer = null
        handler.removeCallbacksAndMessages(null)
    }

    private fun buildItem(segment: Segment, outW: Int, outH: Int): EditedMediaItem {
        val clip = segment.clip
        val mediaItem = MediaItem.Builder()
            .setUri(clip.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(segment.startMs)
                    .setEndPositionMs(segment.endMs)
                    .build(),
            )
            .build()

        val videoEffects = mutableListOf<Effect>()
        val crop = clip.crop.normalized()
        if (!crop.isFull) videoEffects += crop.toCropEffect()
        // 切り抜いた範囲を出力サイズいっぱいに拡大 (アスペクト比は維持し、余白は黒)
        videoEffects += Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT)

        val builder = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
        if (segment.speed != 1f) {
            builder.setSpeed(ConstantSpeedProvider(segment.speed))
        }
        return builder.build()
    }

    private fun CropRect.toCropEffect(): Crop {
        // NDC (-1..1)。y は上が +1。
        val left = x * 2f - 1f
        val right = (x + w) * 2f - 1f
        val top = 1f - y * 2f
        val bottom = 1f - (y + h) * 2f
        return Crop(left, right, bottom, top)
    }
}

@UnstableApi
private class ConstantSpeedProvider(private val speed: Float) : SpeedProvider {
    override fun getSpeed(timeUs: Long): Float = speed
    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
}

/**
 * 出力フレームと同サイズの透過ビットマップに文字を描画して重ねる。
 * 表示中レイヤーの組み合わせが変わった時だけ再描画し、同じ Bitmap インスタンスを返し続ける
 * (BitmapOverlay はインスタンスが変わった時だけテクスチャを再アップロードする)。
 */
@UnstableApi
private class TextLayersOverlay(
    private val layers: List<TextLayer>,
    private val width: Int,
    private val height: Int,
) : BitmapOverlay() {

    private var cachedKey: List<Long>? = null
    private var cachedBitmap: Bitmap? = null

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val timeMs = presentationTimeUs / 1000
        val active = layers.filter { it.isVisibleAt(timeMs) }
        val key = active.map { it.id }
        val cached = cachedBitmap
        if (cached != null && key == cachedKey) return cached

        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        active.forEach { TextRenderer.draw(canvas, it, width, height) }
        cachedBitmap = bitmap
        cachedKey = key
        return bitmap
    }
}
