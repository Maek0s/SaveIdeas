package com.maek0s.saveideas.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

internal data class NotebookColors(
    val canvas: Color,
    val panel: Color,
    val well: Color,
    val line: Color,
    val fieldLine: Color,
    val text: Color,
    val secondary: Color,
    val brand: Color,
    val brandHover: Color,
    val brandPress: Color,
    val onBrand: Color,
    val brandSubtle: Color,
    val brandText: Color,
    val focus: Color,
    val hover: Color,
    val press: Color,
    val danger: Color,
    val dangerSurface: Color,
)

private val Day = NotebookColors(
    canvas = Color(0xFFF4F6F9),
    panel = Color(0xFFFFFFFF),
    well = Color(0xFFF0F3F8),
    line = Color(0xFFDFE5ED),
    fieldLine = Color(0xFF8995A7),
    text = Color(0xFF182234),
    secondary = Color(0xFF4D5C71),
    brand = Color(0xFF234CB5),
    brandHover = Color(0xFF1E429F),
    brandPress = Color(0xFF193887),
    onBrand = Color.White,
    brandSubtle = Color(0xFFE7EEFC),
    brandText = Color(0xFF2347A4),
    focus = Color(0xFF2D58C8),
    hover = Color(0xFFF0F4FA),
    press = Color(0xFFE2E9F5),
    danger = Color(0xFF9C2439),
    dangerSurface = Color(0xFFFBECEF),
)

private val Night = NotebookColors(
    canvas = Color(0xFF121925),
    panel = Color(0xFF1A2434),
    well = Color(0xFF202C40),
    line = Color(0xFF354255),
    fieldLine = Color(0xFF8293AB),
    text = Color(0xFFF0F4FA),
    secondary = Color(0xFFB6C2D3),
    brand = Color(0xFF9DB9FF),
    brandHover = Color(0xFFB2C7FF),
    brandPress = Color(0xFF8BAAFF),
    onBrand = Color(0xFF14264D),
    brandSubtle = Color(0xFF293C64),
    brandText = Color(0xFFC0D2FF),
    focus = Color(0xFFA8C1FF),
    hover = Color(0xFF25334A),
    press = Color(0xFF31425E),
    danger = Color(0xFFFFADB8),
    dangerSurface = Color(0xFF472630),
)

private val LocalColors = staticCompositionLocalOf { Day }
internal val notebookColors: NotebookColors
    @Composable get() = LocalColors.current

@Composable
internal fun NotebookTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalColors provides if (isSystemInDarkTheme()) Night else Day, content = content)
}

internal enum class TextRole(size: Int, line: Int, weight: FontWeight) {
    Page(32, 40, FontWeight.Bold),
    Section(22, 29, FontWeight.SemiBold),
    Card(18, 25, FontWeight.SemiBold),
    Brand(18, 24, FontWeight.Bold),
    Action(14, 20, FontWeight.SemiBold),
    Body(16, 24, FontWeight.Normal),
    Small(14, 21, FontWeight.Normal),
    Caption(12, 18, FontWeight.Medium),
    ;

    val style = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = weight,
    )
}

@Composable
internal fun NotebookText(
    text: String,
    modifier: Modifier = Modifier,
    role: TextRole = TextRole.Body,
    color: Color = notebookColors.text,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = role.style.copy(color = color, textAlign = align ?: TextAlign.Unspecified),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}
