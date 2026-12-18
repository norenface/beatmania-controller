package com.offline.videoeditor.model

import android.graphics.Bitmap
import android.net.Uri
import java.util.concurrent.atomic.AtomicLong

private val idGen = AtomicLong(1)
fun newId(): Long = idGen.getAndIncrement()

/** 再生速度の選択肢 (スロー / 等速 / 倍速)。 */
val SPEED_OPTIONS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.5f, 2.0f, 3.0f)

/** 切り抜き範囲。すべて表示座標系 (回転適用後) の 0..1 正規化値。y は上端基準。 */
data class CropRect(
    val x: Float = 0f,
    val y: Float = 0f,
    val w: Float = 1f,
    val h: Float = 1f,
) {
    val isFull: Boolean get() = x <= 0.001f && y <= 0.001f && w >= 0.999f && h >= 0.999f

    fun normalized(): CropRect {
        val nw = w.coerceIn(MIN_SIZE, 1f)
        val nh = h.coerceIn(MIN_SIZE, 1f)
        return CropRect(x.coerceIn(0f, 1f - nw), y.coerceIn(0f, 1f - nh), nw, nh)
    }

    companion object {
        const val MIN_SIZE = 0.05f
    }
}

/** クリップ内の時間区間に対する速度指定 (ソース動画の時間軸, ms)。 */
data class SpeedRegion(
    val id: Long = newId(),
    val startMs: Long,
    val endMs: Long,
    val speed: Float,
)

data class Clip(
    val id: Long = newId(),
    val uri: Uri,
    val name: String,
    val durationMs: Long,
    /** 回転適用後の表示サイズ */
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
    val thumbnail: Bitmap?,
    val trimStartMs: Long = 0,
    val trimEndMs: Long = durationMs,
    val speed: Float = 1f,
    val speedRegions: List<SpeedRegion> = emptyList(),
    val crop: CropRect = CropRect(),
) {
    /** 切り抜き後のアスペクト比 (幅/高さ) */
    val croppedAspect: Float
        get() = (width * crop.w) / (height * crop.h).coerceAtLeast(1f)
}

/**
 * 実際の再生・書き出し単位。クリップのトリム範囲を速度区間で分割したもの。
 * [startMs]..[endMs] はソース時間, 出力上の長さは (end-start)/speed。
 */
data class Segment(
    val clip: Clip,
    val startMs: Long,
    val endMs: Long,
    val speed: Float,
) {
    val sourceDurationMs: Long get() = endMs - startMs
    val outputDurationMs: Long get() = (sourceDurationMs / speed).toLong()
}

private const val MIN_SEGMENT_MS = 40L

fun Clip.segments(): List<Segment> {
    val start = trimStartMs.coerceIn(0, durationMs)
    val end = trimEndMs.coerceIn(start, durationMs)
    if (end - start < MIN_SEGMENT_MS) return emptyList()

    // トリム範囲にクランプし、開始順に並べ、重なりは後の区間の開始を後ろへずらして解消
    val regions = speedRegions
        .map { it.copy(startMs = it.startMs.coerceIn(start, end), endMs = it.endMs.coerceIn(start, end)) }
        .filter { it.endMs - it.startMs >= MIN_SEGMENT_MS }
        .sortedBy { it.startMs }

    val result = mutableListOf<Segment>()
    var cursor = start
    for (r in regions) {
        val rs = maxOf(r.startMs, cursor)
        if (r.endMs - rs < MIN_SEGMENT_MS) continue
        if (rs - cursor >= MIN_SEGMENT_MS) {
            result += Segment(this, cursor, rs, speed)
        } else if (rs > cursor && result.isNotEmpty()) {
            // ごく短い隙間は直前の区間に吸収
            result[result.lastIndex] = result.last().copy(endMs = rs)
        }
        result += Segment(this, rs, r.endMs, r.speed)
        cursor = r.endMs
    }
    if (end - cursor >= MIN_SEGMENT_MS) {
        result += Segment(this, cursor, end, speed)
    } else if (end > cursor && result.isNotEmpty()) {
        result[result.lastIndex] = result.last().copy(endMs = end)
    }
    return result
}

fun List<Clip>.allSegments(): List<Segment> = flatMap { it.segments() }

fun List<Segment>.totalOutputMs(): Long = sumOf { it.outputDurationMs }

/**
 * 文字レイヤー。時間は出力 (編集後) タイムライン上の ms。
 * 位置 [x],[y] は出力フレーム上のテキスト中心 (0..1)。
 * [fontSize] は出力フレーム短辺 1080px 換算のピクセルサイズ。
 */
data class TextLayer(
    val id: Long = newId(),
    val text: String = "テキスト",
    val startMs: Long = 0,
    val endMs: Long = 3000,
    val fontSize: Float = 72f,
    val bold: Boolean = true,
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val strokeColor: Int = 0xFF000000.toInt(),
    val strokeEnabled: Boolean = true,
    val x: Float = 0.5f,
    val y: Float = 0.8f,
) {
    fun isVisibleAt(timeMs: Long): Boolean = timeMs in startMs until endMs
}

enum class OutputAspect(val label: String, val ratio: Float?) {
    AUTO("自動", null),
    PORTRAIT_9_16("9:16", 9f / 16f),
    LANDSCAPE_16_9("16:9", 16f / 9f),
    SQUARE("1:1", 1f),
    PORTRAIT_3_4("3:4", 3f / 4f),
}

enum class OutputResolution(val label: String, val shortSide: Int) {
    P480("480p", 480),
    P720("720p", 720),
    P1080("1080p", 1080),
}

data class OutputSettings(
    val aspect: OutputAspect = OutputAspect.AUTO,
    val resolution: OutputResolution = OutputResolution.P1080,
)

/** 出力フレームサイズ (偶数) を決める。AUTO は先頭クリップの切り抜き後アスペクト。 */
fun computeOutputSize(clips: List<Clip>, settings: OutputSettings): Pair<Int, Int> {
    val ratio = settings.aspect.ratio ?: clips.firstOrNull()?.croppedAspect ?: (9f / 16f)
    val short = settings.resolution.shortSide
    val (w, h) = if (ratio >= 1f) {
        Pair(short * ratio, short.toFloat())
    } else {
        Pair(short.toFloat(), short / ratio)
    }
    // 長辺が大きくなりすぎないよう制限 (エンコーダ互換性)
    val maxLong = (short * 16f / 9f)
    val scale = minOf(1f, maxLong / maxOf(w, h))
    fun even(v: Float) = (((v * scale).toInt()) / 2 * 2).coerceAtLeast(2)
    return Pair(even(w), even(h))
}

fun formatMs(ms: Long): String {
    val clamped = ms.coerceAtLeast(0)
    val totalSec = clamped / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    val tenths = (clamped % 1000) / 100
    return "%d:%02d.%d".format(m, s, tenths)
}
