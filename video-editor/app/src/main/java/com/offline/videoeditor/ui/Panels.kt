package com.offline.videoeditor.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.offline.videoeditor.EditorViewModel
import com.offline.videoeditor.ExportState
import com.offline.videoeditor.model.Clip
import com.offline.videoeditor.model.CropRect
import com.offline.videoeditor.model.OutputAspect
import com.offline.videoeditor.model.OutputResolution
import com.offline.videoeditor.model.SPEED_OPTIONS
import com.offline.videoeditor.model.allSegments
import com.offline.videoeditor.model.formatMs
import com.offline.videoeditor.model.segments
import com.offline.videoeditor.model.totalOutputMs

private fun speedLabel(s: Float): String = when (s) {
    1f -> "1x(等速)"
    else -> (if (s % 1f == 0f) s.toInt().toString() else s.toString()) + "x"
}

// ======================= クリップ =======================

@Composable
fun ClipsPanel(vm: EditorViewModel) {
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        vm.importVideos(uris)
    }
    val pickDocs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.importVideos(uris)
    }

    SectionCard {
        SectionTitle("動画を追加")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton(
                "＋ ギャラリー",
                { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                Modifier.weight(1f),
                enabled = !vm.isImporting,
            )
            BigButton(
                "＋ ファイル",
                { pickDocs.launch(arrayOf("video/*")) },
                Modifier.weight(1f),
                enabled = !vm.isImporting,
                primary = false,
            )
        }
        if (vm.isImporting) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Hint("読み込み中…")
        }
        Hint("複数選択できます。リストの順番どおりに繋げて再生・書き出しします。")
    }

    if (vm.clips.isEmpty()) {
        Hint("まだクリップがありません。")
        return
    }

    vm.clips.forEachIndexed { index, clip ->
        val selected = clip.id == vm.selectedClipId
        val outMs = clip.segments().totalOutputMs()
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Surface2)
                .border(if (selected) 3.dp else 0.dp, if (selected) Accent else Color.Transparent, RoundedCornerShape(16.dp))
                .clickable { vm.selectClip(clip.id) }
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(clip, Modifier.size(84.dp, 60.dp))
                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(
                        "${index + 1}. ${clip.name}",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Hint("使用 ${formatMs(clip.trimStartMs)}〜${formatMs(clip.trimEndMs)} / 出力 ${formatMs(outMs)}")
                    val extras = buildList {
                        if (clip.speed != 1f) add("速度 ${speedLabel(clip.speed)}")
                        if (clip.speedRegions.isNotEmpty()) add("区間速度 ${clip.speedRegions.size}")
                        if (!clip.crop.isFull) add("切り抜き")
                        if (!clip.hasAudio) add("音声なし")
                    }
                    if (extras.isNotEmpty()) Text(extras.joinToString(" ・ "), color = Accent, fontSize = 13.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("↑ 上へ", { vm.moveClip(clip.id, -1) }, Modifier.weight(1f), enabled = index > 0, primary = false)
                BigButton("↓ 下へ", { vm.moveClip(clip.id, 1) }, Modifier.weight(1f), enabled = index < vm.clips.lastIndex, primary = false)
                BigButton("削除", { vm.removeClip(clip.id) }, Modifier.weight(1f), danger = true)
            }
        }
    }
}

@Composable
private fun Thumbnail(clip: Clip, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(Color.DarkGray), contentAlignment = Alignment.Center) {
        val bmp = clip.thumbnail
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text("🎬", fontSize = 24.sp)
        }
    }
}

@Composable
private fun selectedClipHeader(vm: EditorViewModel): Clip? {
    val clip = vm.selectedClip
    if (clip == null) {
        SectionCard {
            Hint("「クリップ」タブで編集するクリップを選んでください。")
        }
        return null
    }
    val index = vm.clips.indexOf(clip)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Thumbnail(clip, Modifier.size(64.dp, 44.dp))
        Text(
            "  編集中: ${index + 1}. ${clip.name}",
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (vm.clips.size > 1) {
        ChoiceRow(vm.clips, clip, { "${vm.clips.indexOf(it) + 1}" }) { vm.selectClip(it.id) }
    }
    return clip
}

// ======================= トリム =======================

@Composable
fun TrimPanel(vm: EditorViewModel) {
    val clip = selectedClipHeader(vm) ?: return
    SectionCard {
        SectionTitle("トリミング (使用する区間)")
        TimeRangeSlider(
            startMs = clip.trimStartMs,
            endMs = clip.trimEndMs,
            maxMs = clip.durationMs,
            onChange = { s, e -> vm.setTrim(clip.id, s, e) },
        )
        NudgeRow(
            "開始",
            onNudge = { d -> vm.setTrim(clip.id, clip.trimStartMs + d, clip.trimEndMs) },
            onSetCurrent = { vm.currentSourcePositionFor(clip.id)?.let { vm.setTrim(clip.id, it, clip.trimEndMs) } },
        )
        NudgeRow(
            "終了",
            onNudge = { d -> vm.setTrim(clip.id, clip.trimStartMs, clip.trimEndMs + d) },
            onSetCurrent = { vm.currentSourcePositionFor(clip.id)?.let { vm.setTrim(clip.id, clip.trimStartMs, it) } },
        )
        BigButton("トリムをリセット", { vm.setTrim(clip.id, 0, clip.durationMs) }, Modifier.fillMaxWidth(), primary = false)
        Hint("元の長さ ${formatMs(clip.durationMs)}。「現在」はプレビューの再生位置 (このクリップ再生中のみ) を使います。")
    }
}

// ======================= 速度 =======================

@Composable
fun SpeedPanel(vm: EditorViewModel) {
    val clip = selectedClipHeader(vm) ?: return
    SectionCard {
        SectionTitle("クリップ全体の速度")
        ChoiceRow(SPEED_OPTIONS, clip.speed, ::speedLabel) { vm.setClipSpeed(clip.id, it) }
        Hint("出力の長さ: ${formatMs(clip.segments().totalOutputMs())}")
    }
    SectionCard {
        SectionTitle("指定区間の速度 (スロー / 倍速)")
        Hint("区間内だけクリップ全体の速度より優先されます。時間は元動画上の位置です。")
        clip.speedRegions.forEachIndexed { i, region ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Surface3)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("区間 ${i + 1}", fontWeight = FontWeight.Bold, color = Accent)
                TimeRangeSlider(
                    startMs = region.startMs,
                    endMs = region.endMs,
                    minMs = clip.trimStartMs,
                    maxMs = clip.trimEndMs,
                    onChange = { s, e -> vm.updateSpeedRegion(clip.id, region.copy(startMs = s, endMs = maxOf(e, s))) },
                )
                NudgeRow(
                    "開始",
                    onNudge = { d -> vm.updateSpeedRegion(clip.id, region.copy(startMs = (region.startMs + d).coerceIn(clip.trimStartMs, region.endMs))) },
                    onSetCurrent = {
                        vm.currentSourcePositionFor(clip.id)?.let {
                            vm.updateSpeedRegion(clip.id, region.copy(startMs = it.coerceAtMost(region.endMs)))
                        }
                    },
                )
                NudgeRow(
                    "終了",
                    onNudge = { d -> vm.updateSpeedRegion(clip.id, region.copy(endMs = (region.endMs + d).coerceIn(region.startMs, clip.trimEndMs))) },
                    onSetCurrent = {
                        vm.currentSourcePositionFor(clip.id)?.let {
                            vm.updateSpeedRegion(clip.id, region.copy(endMs = it.coerceAtLeast(region.startMs)))
                        }
                    },
                )
                ChoiceRow(SPEED_OPTIONS, region.speed, ::speedLabel) {
                    vm.updateSpeedRegion(clip.id, region.copy(speed = it))
                }
                BigButton("この区間を削除", { vm.removeSpeedRegion(clip.id, region.id) }, Modifier.fillMaxWidth(), danger = true)
            }
        }
        BigButton("＋ 速度区間を追加", { vm.addSpeedRegion(clip.id) }, Modifier.fillMaxWidth())
    }
}

// ======================= 切り抜き =======================

@Composable
fun CropPanel(vm: EditorViewModel) {
    val clip = selectedClipHeader(vm) ?: return
    val crop = clip.crop.normalized()
    val srcAspect = clip.width.toFloat() / clip.height

    SectionCard {
        SectionTitle("切り抜き / ズーム")
        Hint("枠をドラッグで移動、2本指ピンチで拡大・縮小。切り抜いた範囲が出力いっぱいに拡大されます。")
        CropEditor(clip) { vm.setCrop(clip.id, it) }
        Text(
            "元サイズ ${clip.width}×${clip.height} → 切り抜き ${(crop.w * clip.width).toInt()}×${(crop.h * clip.height).toInt()} px",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
        )
    }
    SectionCard {
        SectionTitle("比率プリセット")
        val presets = listOf("全体" to null, "9:16" to 9f / 16f, "1:1" to 1f, "16:9" to 16f / 9f, "4:3" to 4f / 3f, "3:4" to 3f / 4f)
        ChoiceRow(presets, null, { it.first }) { (_, ratio) ->
            if (ratio == null) {
                vm.setCrop(clip.id, CropRect())
            } else {
                val (w, h) = if (srcAspect > ratio) Pair(ratio / srcAspect, 1f) else Pair(1f, srcAspect / ratio)
                vm.setCrop(clip.id, CropRect((1f - w) / 2f, (1f - h) / 2f, w, h))
            }
        }
        Hint("出力の縦横比は「書き出し」タブで設定します (自動 = 先頭クリップの切り抜き比率)。")
    }
    SectionCard {
        SectionTitle("数値で調整 (%)")
        fun pct(v: Float) = "${(v * 100).toInt()}%"
        LabeledSlider("X (左端)", pct(crop.x), crop.x, 0f..1f, { vm.setCrop(clip.id, crop.copy(x = it)) })
        LabeledSlider("Y (上端)", pct(crop.y), crop.y, 0f..1f, { vm.setCrop(clip.id, crop.copy(y = it)) })
        LabeledSlider("幅", pct(crop.w), crop.w, CropRect.MIN_SIZE..1f, { vm.setCrop(clip.id, crop.copy(w = it)) })
        LabeledSlider("高さ", pct(crop.h), crop.h, CropRect.MIN_SIZE..1f, { vm.setCrop(clip.id, crop.copy(h = it)) })
        LabeledSlider(
            "ズーム (比率維持)",
            "×%.2f".format(1f / maxOf(crop.w, crop.h)),
            1f / maxOf(crop.w, crop.h),
            1f..(1f / CropRect.MIN_SIZE),
            { z ->
                val ratio = crop.w / crop.h
                val base = 1f / z
                val (nw, nh) = if (ratio >= 1f) Pair(base, base / ratio) else Pair(base * ratio, base)
                val cx = crop.x + crop.w / 2
                val cy = crop.y + crop.h / 2
                vm.setCrop(clip.id, CropRect(cx - nw / 2, cy - nh / 2, nw, nh))
            },
        )
    }
}

@Composable
private fun CropEditor(clip: Clip, onChange: (CropRect) -> Unit) {
    val currentClip by rememberUpdatedState(clip)
    val currentOnChange by rememberUpdatedState(onChange)
    val aspect = clip.width.toFloat() / clip.height
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val maxW = maxWidth
        val maxH = 300.dp
        val (w, h) = if (maxW / aspect <= maxH) Pair(maxW, maxW / aspect) else Pair(maxH * aspect, maxH)
        Box(
            Modifier
                .size(w, h)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.DarkGray)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val c = currentClip.crop.normalized()
                        val boxW = size.width.toFloat()
                        val boxH = size.height.toFloat()
                        var nw = c.w / zoom
                        var nh = c.h / zoom
                        if (nw > 1f || nh > 1f) {
                            val f = maxOf(nw, nh)
                            nw /= f; nh /= f
                        }
                        val cx = c.x + c.w / 2 + pan.x / boxW
                        val cy = c.y + c.h / 2 + pan.y / boxH
                        currentOnChange(CropRect(cx - nw / 2, cy - nh / 2, nw, nh).normalized())
                    }
                }
                .drawWithContent {
                    drawContent()
                    val c = currentClip.crop.normalized()
                    val l = c.x * size.width
                    val t = c.y * size.height
                    val rw = c.w * size.width
                    val rh = c.h * size.height
                    val dim = Color.Black.copy(alpha = 0.6f)
                    drawRect(dim, Offset.Zero, Size(size.width, t))
                    drawRect(dim, Offset(0f, t + rh), Size(size.width, size.height - t - rh))
                    drawRect(dim, Offset(0f, t), Size(l, rh))
                    drawRect(dim, Offset(l + rw, t), Size(size.width - l - rw, rh))
                    drawRect(Accent, Offset(l, t), Size(rw, rh), style = Stroke(width = with(density) { 3.dp.toPx() }))
                },
        ) {
            val bmp = clip.thumbnail
            if (bmp != null) {
                Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            }
        }
    }
}

// ======================= 文字 =======================

private val TEXT_COLORS = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFFFEB3B, 0xFFFF9800, 0xFFF44336, 0xFFE91E63,
    0xFF9C27B0, 0xFF3F51B5, 0xFF03A9F4, 0xFF4CAF50, 0xFF8BC34A, 0xFF795548,
).map { it.toInt() }

@Composable
fun TextPanel(vm: EditorViewModel) {
    val total = vm.totalOutputMs
    SectionCard {
        SectionTitle("文字レイヤー (テロップ・セリフ)")
        BigButton("＋ 文字を追加 (現在位置から3秒)", { vm.addTextLayer() }, Modifier.fillMaxWidth())
        if (vm.textLayers.isEmpty()) {
            Hint("まだ文字がありません。")
        } else {
            vm.textLayers.forEachIndexed { i, layer ->
                val sel = layer.id == vm.selectedTextId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (sel) Accent.copy(alpha = 0.25f) else Surface3)
                        .border(if (sel) 2.dp else 0.dp, if (sel) Accent else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable {
                            vm.selectText(layer.id)
                            vm.seekTo(layer.startMs)
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${i + 1}. ${layer.text.replace('\n', ' ')}",
                        Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("${formatMs(layer.startMs)}〜${formatMs(layer.endMs)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    val layer = vm.selectedText ?: return
    val id = layer.id
    SectionCard {
        SectionTitle("内容")
        OutlinedTextField(
            value = layer.text,
            onValueChange = { v -> vm.updateText(id) { it.copy(text = v) } },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyLarge,
            minLines = 2,
            placeholder = { Text("テキストを入力 (絵文字OK 😀)") },
        )
    }
    SectionCard {
        SectionTitle("表示時間 (出力タイムライン)")
        if (total <= 0) {
            Hint("先に動画を追加してください。")
        } else {
            TimeRangeSlider(
                startMs = layer.startMs,
                endMs = layer.endMs,
                maxMs = total,
                onChange = { s, e -> vm.updateText(id) { it.copy(startMs = s, endMs = maxOf(e, s)) } },
            )
            NudgeRow(
                "開始",
                onNudge = { d -> vm.updateText(id) { it.copy(startMs = (it.startMs + d).coerceIn(0, it.endMs)) } },
                onSetCurrent = { vm.updateText(id) { it.copy(startMs = vm.positionMs.coerceAtMost(it.endMs)) } },
            )
            NudgeRow(
                "終了",
                onNudge = { d -> vm.updateText(id) { it.copy(endMs = (it.endMs + d).coerceIn(it.startMs, total)) } },
                onSetCurrent = { vm.updateText(id) { it.copy(endMs = vm.positionMs.coerceAtLeast(it.startMs)) } },
            )
        }
    }
    SectionCard {
        SectionTitle("スタイル")
        LabeledSlider("文字サイズ", layer.fontSize.toInt().toString(), layer.fontSize, 16f..260f, { v ->
            vm.updateText(id) { it.copy(fontSize = v) }
        })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("太字 (Bold)", Modifier.weight(1f))
            Switch(checked = layer.bold, onCheckedChange = { b -> vm.updateText(id) { it.copy(bold = b) } })
        }
        Text("文字色")
        ColorSwatches(TEXT_COLORS, layer.textColor) { c -> vm.updateText(id) { it.copy(textColor = c) } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("フチ取り", Modifier.weight(1f))
            Switch(checked = layer.strokeEnabled, onCheckedChange = { b -> vm.updateText(id) { it.copy(strokeEnabled = b) } })
        }
        if (layer.strokeEnabled) {
            Text("フチ取り色")
            ColorSwatches(TEXT_COLORS, layer.strokeColor) { c -> vm.updateText(id) { it.copy(strokeColor = c) } }
        }
    }
    SectionCard {
        SectionTitle("位置")
        Hint("このタブ表示中はプレビュー上を指でドラッグして移動できます。")
        LabeledSlider("横 (X)", "${(layer.x * 100).toInt()}%", layer.x, 0f..1f, { v -> vm.updateText(id) { it.copy(x = v) } })
        LabeledSlider("縦 (Y)", "${(layer.y * 100).toInt()}%", layer.y, 0f..1f, { v -> vm.updateText(id) { it.copy(y = v) } })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("上", { vm.updateText(id) { it.copy(x = 0.5f, y = 0.12f) } }, Modifier.weight(1f), primary = false)
            BigButton("中央", { vm.updateText(id) { it.copy(x = 0.5f, y = 0.5f) } }, Modifier.weight(1f), primary = false)
            BigButton("下", { vm.updateText(id) { it.copy(x = 0.5f, y = 0.85f) } }, Modifier.weight(1f), primary = false)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton("↑ 奥へ", { vm.moveText(id, -1) }, Modifier.weight(1f), primary = false)
        BigButton("↓ 手前へ", { vm.moveText(id, 1) }, Modifier.weight(1f), primary = false)
        BigButton("削除", { vm.removeText(id) }, Modifier.weight(1f), danger = true)
    }
}

// ======================= 書き出し =======================

@Composable
fun ExportPanel(vm: EditorViewModel) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startExport() else vm.message = "保存には ストレージ 権限が必要です"
    }
    fun requestExport() {
        val needsLegacyPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        if (needsLegacyPermission) permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else vm.startExport()
    }

    val settings = vm.outputSettings
    val (w, h) = vm.outputSize
    val running = vm.exportState is ExportState.Running

    SectionCard {
        SectionTitle("出力の縦横比")
        ChoiceRow(OutputAspect.entries, settings.aspect, { it.label }) {
            if (!running) vm.updateOutputSettings(settings.copy(aspect = it))
        }
        SectionTitle("画質")
        ChoiceRow(OutputResolution.entries, settings.resolution, { it.label }) {
            if (!running) vm.updateOutputSettings(settings.copy(resolution = it))
        }
        Hint("出力: ${w}×${h} / MP4 (H.264 + AAC) / 長さ ${formatMs(vm.totalOutputMs)}")
        Hint("クリップ ${vm.clips.size} 本 (${vm.clips.allSegments().size} 区間) ・ 文字 ${vm.textLayers.size} 個")
    }

    SectionCard {
        when (val state = vm.exportState) {
            is ExportState.Idle -> {
                BigButton(
                    "書き出し (Movies フォルダに保存)",
                    { requestExport() },
                    Modifier.fillMaxWidth(),
                    enabled = vm.clips.isNotEmpty(),
                    minHeight = 64.dp,
                )
                Hint("すべて端末内で処理します。インターネット接続は使用しません。")
            }
            is ExportState.Running -> {
                Text(
                    if (state.saving) "保存中…" else "書き出し中… ${state.percent}%",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Accent,
                )
                LinearProgressIndicator(
                    progress = { state.percent / 100f },
                    modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)),
                )
                if (!state.saving) {
                    BigButton("キャンセル", { vm.cancelExport() }, Modifier.fillMaxWidth(), danger = true)
                }
                Hint("書き出し中はアプリを閉じないでください。")
            }
            is ExportState.Done -> {
                Text("✅ 保存しました", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Accent)
                Text(state.path, color = MaterialTheme.colorScheme.onSurface)
                BigButton("OK", { vm.dismissExportResult() }, Modifier.fillMaxWidth())
            }
            is ExportState.Failed -> {
                Text("⚠ 書き出しできませんでした", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Danger)
                Text(state.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigButton("閉じる", { vm.dismissExportResult() }, Modifier.fillMaxWidth())
            }
        }
    }
}
