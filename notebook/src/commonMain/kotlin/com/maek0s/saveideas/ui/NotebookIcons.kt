package com.maek0s.saveideas.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

internal enum class Glyph { Brand, Star, Plus, Search, Close, Back, Trash, Folder, Check, Edit, Bell }

@Composable
internal fun NotebookLogo() {
    val colors = notebookColors
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)).background(colors.brand),
        contentAlignment = Alignment.Center,
    ) {
        Mark(Glyph.Brand, colors.onBrand, Modifier.size(22.dp))
    }
}

@Composable
internal fun Mark(
    glyph: Glyph,
    color: Color = notebookColors.secondary,
    modifier: Modifier = Modifier.size(20.dp),
    filled: Boolean = false,
) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = 1.65f, cap = StrokeCap.Round)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(color, Offset(x1, y1), Offset(x2, y2), stroke.width, StrokeCap.Round)

            when (glyph) {
                Glyph.Brand -> {
                    drawRoundRect(color, Offset(5f, 4f), Size(14f, 16f), CornerRadius(2f), style = stroke)
                    line(9f, 4f, 9f, 20f)
                    line(12.5f, 9f, 15.5f, 9f)
                    line(12.5f, 13f, 15.5f, 13f)
                }
                Glyph.Star -> {
                    val shape = Path().apply {
                        moveTo(12f, 2.5f)
                        lineTo(15f, 8.5f)
                        lineTo(21.5f, 9.5f)
                        lineTo(16.8f, 14.2f)
                        lineTo(18f, 21f)
                        lineTo(12f, 17.8f)
                        lineTo(6f, 21f)
                        lineTo(7.2f, 14.2f)
                        lineTo(2.5f, 9.5f)
                        lineTo(9f, 8.5f)
                        close()
                    }
                    if (filled) drawPath(shape, color) else drawPath(shape, color, style = stroke)
                }
                Glyph.Plus -> {
                    line(12f, 5f, 12f, 19f)
                    line(5f, 12f, 19f, 12f)
                }
                Glyph.Search -> {
                    drawCircle(color, 6.5f, Offset(10.5f, 10.5f), style = stroke)
                    line(15.5f, 15.5f, 21f, 21f)
                }
                Glyph.Close -> {
                    line(6f, 6f, 18f, 18f)
                    line(6f, 18f, 18f, 6f)
                }
                Glyph.Back -> {
                    line(6f, 12f, 18f, 12f)
                    line(11f, 7f, 6f, 12f)
                    line(11f, 17f, 6f, 12f)
                }
                Glyph.Trash -> {
                    line(4f, 6f, 20f, 6f)
                    line(9f, 3f, 15f, 3f)
                    line(6f, 7f, 7.5f, 20f)
                    line(7.5f, 20f, 16.5f, 20f)
                    line(16.5f, 20f, 18f, 7f)
                    line(10f, 10f, 10f, 17f)
                    line(14f, 10f, 14f, 17f)
                }
                Glyph.Folder -> drawPath(
                    Path().apply {
                        moveTo(4f, 5f)
                        lineTo(9f, 5f)
                        lineTo(11f, 8f)
                        lineTo(20f, 8f)
                        lineTo(20f, 19f)
                        lineTo(4f, 19f)
                        close()
                    },
                    color, style = stroke,
                )
                Glyph.Check -> {
                    line(5f, 12f, 10f, 17f)
                    line(10f, 17f, 19f, 7f)
                }
                Glyph.Edit -> drawPath(
                    Path().apply {
                        moveTo(4f, 20f)
                        lineTo(5f, 15f)
                        lineTo(16f, 4f)
                        lineTo(20f, 8f)
                        lineTo(9f, 19f)
                        close()
                        moveTo(14f, 6f)
                        lineTo(18f, 10f)
                    },
                    color, style = stroke,
                )
                Glyph.Bell -> {
                    drawPath(
                        Path().apply {
                            moveTo(5f, 17f)
                            lineTo(19f, 17f)
                            lineTo(17.5f, 14.5f)
                            lineTo(17.5f, 10f)
                            cubicTo(17.5f, 6.5f, 15f, 4f, 12f, 4f)
                            cubicTo(9f, 4f, 6.5f, 6.5f, 6.5f, 10f)
                            lineTo(6.5f, 14.5f)
                            close()
                        },
                        color, style = stroke,
                    )
                    line(10f, 20.5f, 14f, 20.5f)
                }
            }
        }
    }
}
