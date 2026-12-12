package com.maek0s.saveideas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF762F45), onPrimary = Color(0xFFFFF9F9),
    primaryContainer = Color(0xFFF1DFE4), onPrimaryContainer = Color(0xFF762F45),
    background = Color(0xFFF6F1E8), onBackground = Color(0xFF282222),
    surface = Color(0xFFFFFCF6), onSurface = Color(0xFF282222),
    surfaceVariant = Color(0xFFEEE6D9), onSurfaceVariant = Color(0xFF665954),
    surfaceContainer = Color(0xFFEFE3DA), outline = Color(0xFF89776B),
    outlineVariant = Color(0xFFD7C8BB), error = Color(0xFF992B36), onError = Color(0xFFFFF9F9),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF4A9B9), onPrimary = Color(0xFF361322),
    primaryContainer = Color(0xFF4A2D37), onPrimaryContainer = Color(0xFFF4A9B9),
    background = Color(0xFF221E1E), onBackground = Color(0xFFF7EDE5),
    surface = Color(0xFF302929), onSurface = Color(0xFFF7EDE5),
    surfaceVariant = Color(0xFF2A2424), onSurfaceVariant = Color(0xFFC9B8AE),
    surfaceContainer = Color(0xFF3A2A2E), outline = Color(0xFFA78D88),
    outlineVariant = Color(0xFF594847), error = Color(0xFFFFADB4), onError = Color(0xFF420511),
)

private val NotebookType = Typography(
    displayMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 52.sp, lineHeight = 58.sp),
    displaySmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 36.sp, lineHeight = 42.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 30.sp, lineHeight = 37.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 23.sp, lineHeight = 29.sp),
)

@Composable
internal fun NotebookTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = NotebookType,
        content = content,
    )
}

internal enum class Glyph { Feather, Book, Star, Plus, Search, Close, Arrow }

@Composable
internal fun Mark(
    glyph: Glyph,
    color: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier.size(21.dp),
    filled: Boolean = false,
) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = 1.65f, cap = StrokeCap.Round)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(color, Offset(x1, y1), Offset(x2, y2), stroke.width, StrokeCap.Round)
            when (glyph) {
                Glyph.Plus -> { line(12f, 4f, 12f, 20f); line(4f, 12f, 20f, 12f) }
                Glyph.Close -> { line(6f, 6f, 18f, 18f); line(6f, 18f, 18f, 6f) }
                Glyph.Arrow -> { line(6f, 18f, 18f, 6f); line(10f, 6f, 18f, 6f); line(18f, 6f, 18f, 14f) }
                Glyph.Search -> {
                    drawCircle(color, 6.5f, Offset(10.5f, 10.5f), style = stroke)
                    line(15.5f, 15.5f, 21f, 21f)
                }
                Glyph.Book -> {
                    drawRoundRect(color, Offset(4f, 3f), Size(16f, 18f), CornerRadius(2f), style = stroke)
                    line(8f, 3f, 8f, 21f)
                    line(11f, 8f, 16f, 8f)
                    line(11f, 12f, 16f, 12f)
                }
                Glyph.Star -> {
                    val shape = Path().apply {
                        moveTo(12f, 2.5f)
                        lineTo(15f, 8.5f); lineTo(21.5f, 9.5f); lineTo(16.8f, 14.2f)
                        lineTo(18f, 21f); lineTo(12f, 17.8f); lineTo(6f, 21f)
                        lineTo(7.2f, 14.2f); lineTo(2.5f, 9.5f); lineTo(9f, 8.5f)
                        close()
                    }
                    if (filled) drawPath(shape, color) else drawPath(shape, color, style = stroke)
                }
                Glyph.Feather -> {
                    val shape = Path().apply {
                        moveTo(7.5f, 16f)
                        cubicTo(6.5f, 11.5f, 10f, 7f, 18f, 5.5f)
                        cubicTo(17f, 11.5f, 14f, 15.5f, 9.5f, 16.5f)
                        lineTo(6.5f, 19.5f); lineTo(5.5f, 18.5f); lineTo(14f, 9.5f)
                        close()
                    }
                    drawPath(shape, color)
                }
            }
        }
    }
}
