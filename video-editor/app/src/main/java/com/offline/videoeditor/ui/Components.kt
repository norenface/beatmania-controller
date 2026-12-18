package com.offline.videoeditor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.offline.videoeditor.model.formatMs

/** 指で押しやすい大きめボタン */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    danger: Boolean = false,
    minHeight: Dp = 52.dp,
) {
    val padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    if (primary || danger) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = minHeight),
            contentPadding = padding,
            shape = RoundedCornerShape(14.dp),
            colors = if (danger) ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White)
            else ButtonDefaults.buttonColors(),
        ) { Text(text, style = MaterialTheme.typography.labelLarge) }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = minHeight),
            contentPadding = padding,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Surface3),
        ) { Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface) }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface2)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** 選択式チップ (大きめ) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceRow(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { opt ->
            val isSel = opt == selected
            Box(
                Modifier
                    .heightIn(min = 46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSel) Accent else Surface3)
                    .clickable { onSelect(opt) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(opt),
                    color = if (isSel) Color.Black else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorSwatches(colors: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        colors.forEach { c ->
            val isSel = c == selected
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .border(if (isSel) 4.dp else 1.dp, if (isSel) Accent else Color.Gray, CircleShape)
                    .clickable { onSelect(c) },
            )
        }
    }
}

/** ラベル付きスライダー */
@Composable
fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    enabled: Boolean = true,
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = MaterialTheme.colorScheme.onSurface)
            Text(valueText, color = Accent, fontWeight = FontWeight.Bold)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, enabled = enabled)
    }
}

/** 時間区間 (ms) の範囲スライダー */
@Composable
fun TimeRangeSlider(
    startMs: Long,
    endMs: Long,
    maxMs: Long,
    onChange: (Long, Long) -> Unit,
    minMs: Long = 0,
    enabled: Boolean = true,
) {
    val lo = minMs.toFloat()
    val hi = maxOf(maxMs, minMs + 1).toFloat()
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("開始 ${formatMs(startMs)}", color = Accent, fontWeight = FontWeight.Bold)
            Text("長さ ${formatMs(endMs - startMs)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("終了 ${formatMs(endMs)}", color = Accent, fontWeight = FontWeight.Bold)
        }
        RangeSlider(
            value = startMs.toFloat().coerceIn(lo, hi)..endMs.toFloat().coerceIn(lo, hi),
            onValueChange = { r -> onChange(r.start.toLong(), r.endInclusive.toLong()) },
            valueRange = lo..hi,
            enabled = enabled,
        )
    }
}

/** 時刻の微調整ボタン列: [-1s][-0.1s][+0.1s][+1s] */
@Composable
fun NudgeRow(label: String, onNudge: (Long) -> Unit, onSetCurrent: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.padding(end = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf(-1000L to "-1s", -100L to "-0.1", 100L to "+0.1", 1000L to "+1s").forEach { (d, t) ->
            BigButton(t, { onNudge(d) }, Modifier.weight(1f), primary = false, minHeight = 44.dp)
        }
        if (onSetCurrent != null) {
            BigButton("現在", onSetCurrent, Modifier.weight(1.2f), primary = false, minHeight = 44.dp)
        }
    }
}
