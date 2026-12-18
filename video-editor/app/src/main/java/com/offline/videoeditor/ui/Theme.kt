package com.offline.videoeditor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Accent = Color(0xFFFFB300)
val Surface1 = Color(0xFF16161D)
val Surface2 = Color(0xFF22222C)
val Surface3 = Color(0xFF2E2E3A)
val Danger = Color(0xFFEF5350)

private val colors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.Black,
    secondary = Color(0xFF80CBC4),
    onSecondary = Color.Black,
    background = Color.Black,
    onBackground = Color(0xFFECECF1),
    surface = Surface1,
    onSurface = Color(0xFFECECF1),
    surfaceVariant = Surface2,
    onSurfaceVariant = Color(0xFFB8B8C6),
    error = Danger,
)

private val typography = Typography().let { t ->
    t.copy(
        bodyLarge = t.bodyLarge.copy(fontSize = 17.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 15.sp),
        labelLarge = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
    )
}

@Composable
fun EditorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
