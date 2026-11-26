package com.mouya.motalk.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Colors = lightColorScheme(
    primary = Color(0xFF246BFE),
    onPrimary = Color.White,
    secondary = Color(0xFF5D78B5),
    background = Color(0xFFF4F6FB),
    surface = Color.White,
    onSurface = Color(0xFF18233B),
    onSurfaceVariant = Color(0xFF7C879B),
    error = Color(0xFFCE4455)
)

@Composable
fun MoTalkTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
