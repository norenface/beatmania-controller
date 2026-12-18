package com.offline.videoeditor

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.offline.videoeditor.engine.MediaIO
import com.offline.videoeditor.engine.PreviewController
import com.offline.videoeditor.engine.VideoExporter
import com.offline.videoeditor.model.Clip
import com.offline.videoeditor.model.CropRect
import com.offline.videoeditor.model.OutputSettings
import com.offline.videoeditor.model.SpeedRegion
import com.offline.videoeditor.model.TextLayer
import com.offline.videoeditor.model.allSegments
import com.offline.videoeditor.model.computeOutputSize
import com.offline.videoeditor.model.totalOutputMs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val percent: Int, val saving: Boolean = false) : ExportState
    data class Done(val path: String) : ExportState
    data class Failed(val message: String) : ExportState
}

@androidx.annotation.OptIn(UnstableApi::class)
class EditorViewModel(app: Application) : AndroidViewModel(app) {

    val preview = PreviewController(app)
    private val exporter = VideoExporter(app)

    var clips by mutableStateOf<List<Clip>>(emptyList())
        private set
    var selectedClipId by mutableStateOf<Long?>(null)
        private set
    var textLayers by mutableStateOf<List<TextLayer>>(emptyList())
        private set
    var selectedTextId by mutableStateOf<Long?>(null)
        private set
    var outputSettings by mutableStateOf(OutputSettings())
        private set
    var exportState by mutableStateOf<ExportState>(ExportState.Idle)
        private set
    var isImporting by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    /** UI がポーリングで更新する現在の出力位置 */
    var positionMs by mutableLongStateOf(0L)
    var isPlaying by mutableStateOf(false)
    /** プレビューで現在表示中のクリップ */
    var currentClipId by mutableStateOf<Long?>(null)
        private set

    val selectedClip: Clip? get() = clips.firstOrNull { it.id == selectedClipId }
    val selectedText: TextLayer? get() = textLayers.firstOrNull { it.id == selectedTextId }
    val totalOutputMs: Long get() = clips.allSegments().totalOutputMs()
    val outputSize: Pair<Int, Int> get() = computeOutputSize(clips, outputSettings)

    private var refreshJob: Job? = null

    // ---------- クリップ ----------

    fun importVideos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            isImporting = true
            var failed = 0
            for (uri in uris) {
                val clip = MediaIO.loadClip(getApplication(), uri)
                if (clip != null) {
                    clips = clips + clip
                    if (selectedClipId == null) selectedClipId = clip.id
                } else {
                    failed++
                }
            }
            isImporting = false
            if (failed > 0) message = "${failed} 件の動画を読み込めませんでした"
            refreshPreview(immediate = true)
        }
    }

    fun selectClip(id: Long) {
        selectedClipId = id
        // 選択クリップの先頭へ移動
        var acc = 0L
        for (c in clips) {
            if (c.id == id) break
            acc += c.segmentsOutputMs()
        }
        seekTo(acc)
    }

    fun moveClip(id: Long, delta: Int) {
        val list = clips.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        clips = list
        refreshPreview(immediate = true)
    }

    fun removeClip(id: Long) {
        clips = clips.filterNot { it.id == id }
        if (selectedClipId == id) selectedClipId = clips.firstOrNull()?.id
        refreshPreview(immediate = true)
    }

    fun updateClip(id: Long, transform: (Clip) -> Clip) {
        clips = clips.map { if (it.id == id) transform(it) else it }
        refreshPreview()
    }

    fun setTrim(id: Long, startMs: Long, endMs: Long) = updateClip(id) {
        val s = startMs.coerceIn(0, it.durationMs)
        val e = endMs.coerceIn(s, it.durationMs)
        it.copy(trimStartMs = s, trimEndMs = e)
    }

    fun setClipSpeed(id: Long, speed: Float) = updateClip(id) { it.copy(speed = speed) }

    fun addSpeedRegion(id: Long) = updateClip(id) { c ->
        val start = c.trimStartMs
        val end = minOf(c.trimEndMs, start + 2000)
        c.copy(speedRegions = c.speedRegions + SpeedRegion(startMs = start, endMs = end, speed = 0.5f))
    }

    fun updateSpeedRegion(clipId: Long, region: SpeedRegion) = updateClip(clipId) { c ->
        c.copy(speedRegions = c.speedRegions.map { if (it.id == region.id) region else it })
    }

    fun removeSpeedRegion(clipId: Long, regionId: Long) = updateClip(clipId) { c ->
        c.copy(speedRegions = c.speedRegions.filterNot { it.id == regionId })
    }

    fun setCrop(id: Long, crop: CropRect) = updateClip(id) { it.copy(crop = crop.normalized()) }

    // ---------- 文字 ----------

    fun addTextLayer() {
        val start = positionMs.coerceAtLeast(0)
        val total = totalOutputMs
        val end = if (total > 0) minOf(total, start + 3000).coerceAtLeast(start + 500) else start + 3000
        val layer = TextLayer(startMs = start, endMs = end, y = 0.75f)
        textLayers = textLayers + layer
        selectedTextId = layer.id
    }

    fun selectText(id: Long?) {
        selectedTextId = id
    }

    fun updateText(id: Long, transform: (TextLayer) -> TextLayer) {
        textLayers = textLayers.map { if (it.id == id) transform(it) else it }
    }

    fun removeText(id: Long) {
        textLayers = textLayers.filterNot { it.id == id }
        if (selectedTextId == id) selectedTextId = null
    }

    fun moveText(id: Long, delta: Int) {
        val list = textLayers.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        textLayers = list
    }

    // ---------- 出力 ----------

    fun updateOutputSettings(settings: OutputSettings) {
        outputSettings = settings
    }

    // ---------- 再生 ----------

    fun togglePlay() = preview.togglePlay()

    fun seekTo(outputMs: Long) {
        preview.seekToOutput(outputMs)
        positionMs = outputMs
    }

    fun pollPlayer() {
        positionMs = preview.currentOutputPositionMs()
        isPlaying = preview.player.isPlaying
        currentClipId = preview.currentSegment()?.clip?.id ?: clips.firstOrNull()?.id
    }

    /** 指定クリップを再生中なら、そのクリップのソース時間上の現在位置 (ms) */
    fun currentSourcePositionFor(clipId: Long): Long? {
        val seg = preview.currentSegment() ?: return null
        if (seg.clip.id != clipId) return null
        return seg.startMs + preview.player.currentPosition.coerceIn(0, seg.sourceDurationMs)
    }

    private fun refreshPreview(immediate: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (!immediate) delay(350) // スライダー操作中に何度も作り直さない
            preview.setSegments(clips.allSegments(), positionMs)
        }
    }

    // ---------- 書き出し ----------

    fun startExport() {
        if (exportState is ExportState.Running) return
        if (clips.allSegments().isEmpty()) {
            message = "動画を追加してください"
            return
        }
        preview.pause()
        val app = getApplication<Application>()
        val tmp = File(app.cacheDir, "export/export_tmp.mp4")
        val (w, h) = outputSize
        exportState = ExportState.Running(0)
        try {
            exporter.start(
                clips = clips,
                textLayers = textLayers,
                outputWidth = w,
                outputHeight = h,
                outputFile = tmp,
                onProgress = { p ->
                    if (exportState is ExportState.Running) exportState = ExportState.Running(p)
                },
                onFinished = { error ->
                    if (error != null) {
                        tmp.delete()
                        exportState = ExportState.Failed(error.message ?: error.toString())
                    } else {
                        exportState = ExportState.Running(100, saving = true)
                        viewModelScope.launch {
                            exportState = try {
                                val path = MediaIO.saveToMovies(app, tmp, MediaIO.newExportFileName())
                                ExportState.Done(path)
                            } catch (e: Exception) {
                                ExportState.Failed("保存に失敗しました: ${e.message}")
                            } finally {
                                tmp.delete()
                            }
                        }
                    }
                },
            )
        } catch (e: Exception) {
            exportState = ExportState.Failed(e.message ?: e.toString())
        }
    }

    fun cancelExport() {
        exporter.cancel()
        exportState = ExportState.Failed("キャンセルしました")
    }

    fun dismissExportResult() {
        exportState = ExportState.Idle
    }

    override fun onCleared() {
        exporter.cancel()
        preview.release()
        super.onCleared()
    }
}

private fun Clip.segmentsOutputMs(): Long = listOf(this).allSegments().totalOutputMs()
