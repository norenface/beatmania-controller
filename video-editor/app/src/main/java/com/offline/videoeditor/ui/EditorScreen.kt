package com.offline.videoeditor.ui

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.offline.videoeditor.EditorViewModel
import com.offline.videoeditor.engine.TextRenderer
import com.offline.videoeditor.model.Clip
import com.offline.videoeditor.model.formatMs
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class EditorTab(val label: String) {
    CLIPS("クリップ"),
    TRIM("トリム"),
    SPEED("速度"),
    CROP("切り抜き"),
    TEXT("文字"),
    EXPORT("書き出し"),
}

@Composable
fun EditorScreen(vm: EditorViewModel) {
    var tab by rememberSaveable { mutableStateOf(EditorTab.CLIPS) }

    // 再生位置のポーリング
    LaunchedEffect(Unit) {
        while (true) {
            vm.pollPlayer()
            delay(50)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(Modifier.fillMaxSize()) {
            val screenH = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
            PreviewPane(
                vm = vm,
                showSelectedText = tab == EditorTab.TEXT,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(screenH * 0.36f),
            )
            Transport(vm)
            TabBar(tab) { tab = it }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Surface1)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    EditorTab.CLIPS -> ClipsPanel(vm)
                    EditorTab.TRIM -> TrimPanel(vm)
                    EditorTab.SPEED -> SpeedPanel(vm)
                    EditorTab.CROP -> CropPanel(vm)
                    EditorTab.TEXT -> TextPanel(vm)
                    EditorTab.EXPORT -> ExportPanel(vm)
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        val msg = vm.message
        if (msg != null) {
            LaunchedEffect(msg) {
                delay(3000)
                vm.message = null
            }
            Snackbar(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
                    .clickable { vm.message = null },
            ) { Text(msg) }
        }
    }
}

@Composable
private fun TabBar(current: EditorTab, onSelect: (EditorTab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EditorTab.entries.forEach { t ->
            val sel = t == current
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (sel) Accent else Surface2)
                    .clickable { onSelect(t) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    t.label,
                    color = if (sel) Color.Black else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun Transport(vm: EditorViewModel) {
    val total = vm.totalOutputMs
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Accent)
                .clickable(enabled = total > 0) { vm.togglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (vm.isPlaying) "❚❚" else "▶",
                color = Color.Black,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Slider(
                value = vm.positionMs.toFloat().coerceIn(0f, maxOf(total, 1).toFloat()),
                onValueChange = { vm.seekTo(it.toLong()) },
                valueRange = 0f..maxOf(total, 1).toFloat(),
                enabled = total > 0,
            )
            Text(
                "${formatMs(vm.positionMs)} / ${formatMs(total)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
            )
        }
    }
}

/**
 * プレビュー。出力フレームのアスペクト比の枠に、現在クリップの切り抜き範囲を
 * 書き出しと同じ「SCALE_TO_FIT」で拡大表示し、その上に文字レイヤーを描画する。
 */
@Composable
private fun PreviewPane(vm: EditorViewModel, showSelectedText: Boolean, modifier: Modifier) {
    val (outW, outH) = vm.outputSize
    val outAspect = outW.toFloat() / outH

    BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val areaW = constraints.maxWidth.toFloat()
        val areaH = constraints.maxHeight.toFloat()
        // 出力フレーム枠 (px)
        val frameW: Float
        val frameH: Float
        if (areaW / areaH > outAspect) {
            frameH = areaH; frameW = areaH * outAspect
        } else {
            frameW = areaW; frameH = areaW / outAspect
        }
        val frameWdp = with(density) { frameW.toDp() }
        val frameHdp = with(density) { frameH.toDp() }

        Box(
            Modifier
                .size(frameWdp, frameHdp)
                .background(Color(0xFF050505))
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            val clip: Clip? = vm.clips.firstOrNull { it.id == vm.currentClipId } ?: vm.clips.firstOrNull()
            if (clip == null) {
                Text(
                    "「クリップ」タブから\n動画を追加してください",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 16.sp,
                )
            } else {
                CroppedVideo(vm, clip, frameW, frameH)
            }
            TextOverlayLayer(vm, showSelectedText)
        }
    }
}

@Composable
private fun CroppedVideo(vm: EditorViewModel, clip: Clip, frameW: Float, frameH: Float) {
    val density = LocalDensity.current
    val crop = clip.crop.normalized()
    val srcW = clip.width.toFloat()
    val srcH = clip.height.toFloat()
    val regionW = crop.w * srcW
    val regionH = crop.h * srcH
    val scale = minOf(frameW / regionW, frameH / regionH)
    val boxW = regionW * scale
    val boxH = regionH * scale
    val videoW = (srcW * scale).roundToInt().coerceAtLeast(1)
    val videoH = (srcH * scale).roundToInt().coerceAtLeast(1)
    val offX = (-crop.x * srcW * scale).roundToInt()
    val offY = (-crop.y * srcH * scale).roundToInt()

    Box(
        Modifier
            .size(with(density) { boxW.toDp() }, with(density) { boxH.toDp() })
            .clipToBounds(),
    ) {
        AndroidView(
            factory = { ctx -> TextureView(ctx).also { vm.preview.attach(it) } },
            onRelease = { vm.preview.detach(it) },
            modifier = Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints.fixed(videoW, videoH))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(offX, offY)
                }
            },
        )
    }
}

@Composable
private fun TextOverlayLayer(vm: EditorViewModel, showSelectedText: Boolean) {
    val selectedId by rememberUpdatedState(vm.selectedTextId)
    val dragEnabled by rememberUpdatedState(showSelectedText)
    val sizeState = remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { sizeState.value = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    val id = selectedId
                    val sz = sizeState.value
                    if (dragEnabled && id != null && sz.width > 0f) {
                        change.consume()
                        vm.updateText(id) {
                            it.copy(
                                x = (it.x + drag.x / sz.width).coerceIn(0f, 1f),
                                y = (it.y + drag.y / sz.height).coerceIn(0f, 1f),
                            )
                        }
                    }
                }
            }
            .drawBehind {
                val t = vm.positionMs
                val w = size.width.toInt()
                val h = size.height.toInt()
                drawIntoCanvas { canvas ->
                    vm.textLayers.forEach { layer ->
                        val visible = layer.isVisibleAt(t) || (showSelectedText && layer.id == vm.selectedTextId)
                        if (visible) TextRenderer.draw(canvas.nativeCanvas, layer, w, h)
                    }
                }
                // 選択中レイヤーの中心マーカー
                val sel = vm.selectedText
                if (showSelectedText && sel != null) {
                    drawCircle(Accent, radius = 10f, center = androidx.compose.ui.geometry.Offset(sel.x * size.width, sel.y * size.height))
                }
            },
    )
}
