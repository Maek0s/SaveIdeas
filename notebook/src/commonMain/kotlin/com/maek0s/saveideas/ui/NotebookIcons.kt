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
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

internal enum class Glyph { Brand, Star, Plus, Search, Close, Back, Trash, Folder, Check, Edit, Bell, Filter, Settings, Forward, Link, Tag, Note, Sections, Bullets, Checkbox, Send, Clock, Contrast, Microphone, Phone, Computer, Globe, Code, Tools, Calculator, Game, Book, Music, Camera, Cart, Home }

@Composable
internal fun NotebookLogo() {
    val colors = notebookColors
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(colors.brand),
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
                Glyph.Microphone -> {
                    drawRoundRect(color, Offset(9f, 3f), Size(6f, 11f), CornerRadius(3f), style = stroke)
                    drawArc(color, 0f, 180f, useCenter = false, Offset(5.5f, 4.5f), Size(13f, 13f), style = stroke)
                    line(12f, 17.5f, 12f, 21f)
                    line(9f, 21f, 15f, 21f)
                }
                Glyph.Phone -> {
                    drawRoundRect(color, Offset(7f, 3f), Size(10f, 18f), CornerRadius(2.5f), style = stroke)
                    line(11f, 18f, 13f, 18f)
                }
                Glyph.Computer -> {
                    drawRoundRect(color, Offset(3.5f, 4.5f), Size(17f, 11.5f), CornerRadius(2f), style = stroke)
                    line(12f, 16f, 12f, 20f)
                    line(8f, 20f, 16f, 20f)
                }
                Glyph.Globe -> {
                    drawCircle(color, 8.5f, Offset(12f, 12f), style = stroke)
                    drawOval(color, Offset(8f, 3.5f), Size(8f, 17f), style = stroke)
                    line(3.5f, 12f, 20.5f, 12f)
                }
                Glyph.Code -> {
                    line(8f, 7f, 3f, 12f)
                    line(3f, 12f, 8f, 17f)
                    line(16f, 7f, 21f, 12f)
                    line(21f, 12f, 16f, 17f)
                    line(13.5f, 5f, 10.5f, 19f)
                }
                Glyph.Tools -> drawPath(
                    // A wrench, with its open end up on the right.
                    Path().apply {
                        moveTo(14.5f, 9.5f)
                        lineTo(14.5f, 6.5f)
                        lineTo(17.5f, 3.5f)
                        cubicTo(12f, 2f, 8.5f, 6f, 10f, 10.5f)
                        lineTo(4f, 16.5f)
                        cubicTo(2.5f, 18.5f, 5.5f, 21.5f, 7.5f, 20f)
                        lineTo(13.5f, 14f)
                        cubicTo(18f, 15.5f, 22f, 12f, 20.5f, 6.5f)
                        lineTo(17.5f, 9.5f)
                        close()
                    },
                    color, style = stroke,
                )
                Glyph.Calculator -> {
                    drawRoundRect(color, Offset(5f, 3f), Size(14f, 18f), CornerRadius(2.5f), style = stroke)
                    line(8.5f, 7.5f, 15.5f, 7.5f)
                    for (y in listOf(12f, 16.5f)) for (x in listOf(8.7f, 12f, 15.3f)) drawCircle(color, 1.1f, Offset(x, y))
                }
                Glyph.Game -> {
                    drawRoundRect(color, Offset(2.5f, 7f), Size(19f, 11f), CornerRadius(5.5f), style = stroke)
                    line(6f, 12.5f, 10f, 12.5f)
                    line(8f, 10.5f, 8f, 14.5f)
                    drawCircle(color, 1.1f, Offset(15f, 14f))
                    drawCircle(color, 1.1f, Offset(17.5f, 11f))
                }
                Glyph.Book -> {
                    for (side in listOf(1f, -1f)) drawPath(
                        Path().apply {
                            fun x(value: Float) = 12f + side * value
                            moveTo(x(0f), 7f)
                            cubicTo(x(2f), 5f, x(5f), 4.5f, x(9f), 5f)
                            lineTo(x(9f), 18f)
                            cubicTo(x(5f), 17.5f, x(2f), 18f, x(0f), 20f)
                        },
                        color, style = stroke,
                    )
                    line(12f, 7f, 12f, 20f)
                }
                Glyph.Music -> {
                    drawCircle(color, 2.8f, Offset(7f, 17.5f), style = stroke)
                    drawCircle(color, 2.8f, Offset(17f, 15.5f), style = stroke)
                    line(9.8f, 17.5f, 9.8f, 6f)
                    line(19.8f, 15.5f, 19.8f, 4f)
                    line(9.8f, 6f, 19.8f, 4f)
                }
                Glyph.Camera -> {
                    drawRoundRect(color, Offset(3f, 7f), Size(18f, 13f), CornerRadius(2.5f), style = stroke)
                    drawCircle(color, 3.5f, Offset(12f, 13.5f), style = stroke)
                    line(9f, 4f, 15f, 4f)
                    line(9f, 4f, 7.5f, 7f)
                    line(15f, 4f, 16.5f, 7f)
                }
                Glyph.Cart -> {
                    drawPath(
                        Path().apply {
                            moveTo(2.5f, 4f)
                            lineTo(5.5f, 4f)
                            lineTo(8f, 15.5f)
                            lineTo(18f, 15.5f)
                            lineTo(20.5f, 7.5f)
                            lineTo(6.3f, 7.5f)
                        },
                        color, style = stroke,
                    )
                    drawCircle(color, 1.4f, Offset(9f, 19.5f))
                    drawCircle(color, 1.4f, Offset(17f, 19.5f))
                }
                Glyph.Home -> {
                    drawPath(
                        Path().apply {
                            moveTo(3f, 11.5f)
                            lineTo(12f, 4f)
                            lineTo(21f, 11.5f)
                            moveTo(5.5f, 9.5f)
                            lineTo(5.5f, 20f)
                            lineTo(18.5f, 20f)
                            lineTo(18.5f, 9.5f)
                        },
                        color, style = stroke,
                    )
                    line(12f, 20f, 12f, 15f)
                }
                Glyph.Contrast -> {
                    drawCircle(color, 8f, Offset(12f, 12f), style = stroke)
                    drawArc(color, -90f, 180f, useCenter = true, Offset(4f, 4f), Size(16f, 16f))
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
                Glyph.Filter -> {
                    line(4f, 7f, 20f, 7f)
                    line(7f, 12.5f, 17f, 12.5f)
                    line(10f, 18f, 14f, 18f)
                }
                Glyph.Settings -> {
                    drawCircle(color, 6f, Offset(12f, 12f), style = stroke)
                    drawCircle(color, 2.2f, Offset(12f, 12f), style = stroke)
                    repeat(8) { tooth ->
                        rotate(tooth * 45f, Offset(12f, 12f)) {
                            drawLine(color, Offset(12f, 6f), Offset(12f, 3.2f), 2.6f, StrokeCap.Round)
                        }
                    }
                }
                Glyph.Tag -> {
                    drawPath(
                        Path().apply {
                            moveTo(4f, 4f)
                            lineTo(12f, 4f)
                            lineTo(20.5f, 12.5f)
                            lineTo(12.5f, 20.5f)
                            lineTo(4f, 12f)
                            close()
                        },
                        color, style = stroke,
                    )
                    drawCircle(color, 1.3f, Offset(8.5f, 8.5f))
                }
                Glyph.Note -> {
                    line(5f, 6f, 19f, 6f)
                    line(5f, 10f, 19f, 10f)
                    line(5f, 14f, 19f, 14f)
                    line(5f, 18f, 13f, 18f)
                }
                Glyph.Sections -> for (top in listOf(4f, 13.5f)) {
                    drawRoundRect(color, Offset(4f, top), Size(16f, 6.5f), CornerRadius(2f), style = stroke)
                }
                Glyph.Bullets -> for (y in listOf(6f, 12f, 18f)) {
                    drawCircle(color, 1.4f, Offset(5f, y))
                    line(10f, y, 20f, y)
                }
                Glyph.Checkbox -> {
                    drawRoundRect(color, Offset(4.5f, 4.5f), Size(15f, 15f), CornerRadius(3f), style = stroke)
                    line(8.5f, 12f, 11f, 14.5f)
                    line(11f, 14.5f, 15.5f, 9.5f)
                }
                Glyph.Send -> {
                    drawPath(
                        Path().apply {
                            moveTo(3.5f, 11f)
                            lineTo(20.5f, 3.5f)
                            lineTo(14.5f, 20.5f)
                            lineTo(11f, 13.5f)
                            close()
                        },
                        color, style = if (filled) Fill else stroke,
                    )
                    if (!filled) line(11f, 13.5f, 20.5f, 3.5f)
                }
                Glyph.Clock -> {
                    drawCircle(color, 8.5f, Offset(12f, 12f), style = stroke)
                    line(12f, 7f, 12f, 12f)
                    line(12f, 12f, 15.5f, 14f)
                }
                Glyph.Forward -> {
                    line(10f, 7f, 15f, 12f)
                    line(10f, 17f, 15f, 12f)
                }
                Glyph.Link -> {
                    line(9f, 12f, 15f, 12f)
                    for (side in listOf(0f, 180f)) rotate(side, Offset(12f, 12f)) {
                        drawPath(
                            Path().apply {
                                moveTo(10f, 7.5f)
                                lineTo(7.5f, 7.5f)
                                cubicTo(1.5f, 7.5f, 1.5f, 16.5f, 7.5f, 16.5f)
                                lineTo(10f, 16.5f)
                            },
                            color, style = stroke,
                        )
                    }
                }
            }
        }
    }
}
