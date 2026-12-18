package com.offline.videoeditor.engine

import android.content.Context
import android.view.TextureView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.offline.videoeditor.model.Segment
import com.offline.videoeditor.model.totalOutputMs

/**
 * ExoPlayer によるプレビュー。セグメントをプレイリストとして順に再生し、
 * 区間ごとの速度は再生パラメータで切り替える。
 * 切り抜きと文字は Compose 側で描画する (書き出しと同じ計算式)。
 */
class PreviewController(context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build().apply {
        repeatMode = Player.REPEAT_MODE_OFF
    }

    var segments: List<Segment> = emptyList()
        private set
    private var outputStarts: LongArray = LongArray(0)

    val totalOutputMs: Long get() = segments.totalOutputMs()

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                applySpeedForCurrent()
            }
        })
    }

    fun attach(view: TextureView) = player.setVideoTextureView(view)
    fun detach(view: TextureView) = player.clearVideoTextureView(view)

    /** 編集内容が変わった時に呼ぶ。可能な限り出力上の再生位置を保つ。 */
    fun setSegments(newSegments: List<Segment>, keepOutputPositionMs: Long) {
        val wasPlaying = player.isPlaying
        segments = newSegments
        outputStarts = LongArray(newSegments.size)
        var acc = 0L
        newSegments.forEachIndexed { i, s ->
            outputStarts[i] = acc
            acc += s.outputDurationMs
        }
        if (newSegments.isEmpty()) {
            player.stop()
            player.clearMediaItems()
            return
        }
        val items = newSegments.mapIndexed { i, s ->
            MediaItem.Builder()
                .setUri(s.clip.uri)
                .setMediaId("seg_$i")
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(s.startMs)
                        .setEndPositionMs(s.endMs)
                        .build(),
                )
                .build()
        }
        val (index, posMs) = locate(keepOutputPositionMs.coerceIn(0, (acc - 1).coerceAtLeast(0)))
        player.setMediaItems(items, index, posMs)
        player.prepare()
        applySpeed(index)
        player.playWhenReady = wasPlaying
    }

    /** 出力タイムライン上の現在位置 (ms) */
    fun currentOutputPositionMs(): Long {
        if (segments.isEmpty()) return 0
        val idx = player.currentMediaItemIndex.coerceIn(0, segments.lastIndex)
        val seg = segments[idx]
        val pos = player.currentPosition.coerceIn(0, seg.sourceDurationMs)
        return outputStarts[idx] + (pos / seg.speed).toLong()
    }

    fun currentSegment(): Segment? =
        segments.getOrNull(player.currentMediaItemIndex.coerceIn(0, (segments.size - 1).coerceAtLeast(0)))

    fun seekToOutput(outputMs: Long) {
        if (segments.isEmpty()) return
        val (index, pos) = locate(outputMs)
        player.seekTo(index, pos)
        applySpeed(index)
    }

    fun togglePlay() {
        if (segments.isEmpty()) return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) seekToOutput(0)
            player.play()
        }
    }

    fun pause() = player.pause()

    fun release() = player.release()

    private fun locate(outputMs: Long): Pair<Int, Long> {
        for (i in segments.indices.reversed()) {
            if (outputMs >= outputStarts[i]) {
                val seg = segments[i]
                val pos = ((outputMs - outputStarts[i]) * seg.speed).toLong().coerceIn(0, seg.sourceDurationMs)
                return i to pos
            }
        }
        return 0 to 0L
    }

    private fun applySpeedForCurrent() = applySpeed(player.currentMediaItemIndex)

    private fun applySpeed(index: Int) {
        val seg = segments.getOrNull(index) ?: return
        if (player.playbackParameters.speed != seg.speed) {
            player.playbackParameters = PlaybackParameters(seg.speed)
        }
    }
}
