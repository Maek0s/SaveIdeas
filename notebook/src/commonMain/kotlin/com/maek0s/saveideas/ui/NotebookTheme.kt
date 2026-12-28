package com.maek0s.saveideas.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.maek0s.saveideas.domain.Appearance
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.ProjectColor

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
    /** The idea is not ready yet. */
    val unfinished: Ink,
    /** The idea is being developed. */
    val development: Ink,
    /** One for each [ProjectColor], in its order; [inkIndexes] shares them out. None looks like [unfinished] or [development]. */
    val inks: List<Ink>,
) {
    fun ink(color: ProjectColor): Ink = inks[color.ordinal]
}

/** A text and the surface it is written on. */
internal data class Ink(val text: Color, val surface: Color)

// Plain grays, so that the only colors are the ones that say something: the project, the state and what can be done.
internal val Day = NotebookColors(
    canvas = Color(0xFFF3F3F4),
    panel = Color(0xFFFFFFFF),
    well = Color(0xFFEFEFF1),
    line = Color(0xFFDCDCDF),
    fieldLine = Color(0xFF85868C),
    text = Color(0xFF1C1D20),
    secondary = Color(0xFF55575E),
    brand = Color(0xFF26272B),
    brandHover = Color(0xFF3A3B40),
    brandPress = Color(0xFF111214),
    onBrand = Color(0xFFFFFFFF),
    brandSubtle = Color(0xFFE3E3E7),
    brandText = Color(0xFF26272B),
    focus = Color(0xFF26272B),
    hover = Color(0xFFF7F7F8),
    press = Color(0xFFE6E6E9),
    danger = Color(0xFFA32A1E),
    dangerSurface = Color(0xFFFBEAE7),
    unfinished = Ink(Color(0xFF6B4A00), Color(0xFFFBE7B2)),
    development = Ink(Color(0xFF1B5080), Color(0xFFD9E9F9)),
    inks = listOf(
        Ink(Color(0xFF8F3B1B), Color(0xFFF9D5C6)),
        Ink(Color(0xFF5A3FA0), Color(0xFFDDD3F8)),
        Ink(Color(0xFF8A2A56), Color(0xFFF8CFE0)),
        Ink(Color(0xFF3F5A12), Color(0xFFD9E8B4)),
        Ink(Color(0xFF0D564D), Color(0xFFB5E3DB)),
        Ink(Color(0xFF654A35), Color(0xFFE8D8CB)),
        Ink(Color(0xFF7A2E8A), Color(0xFFF0D3F6)),
    ),
)

internal val Night = NotebookColors(
    canvas = Color(0xFF17181A),
    panel = Color(0xFF232427),
    well = Color(0xFF303135),
    line = Color(0xFF3B3C41),
    fieldLine = Color(0xFF8B8D94),
    text = Color(0xFFF0F0F2),
    secondary = Color(0xFFB5B7BD),
    brand = Color(0xFFE9E9EC),
    brandHover = Color(0xFFFFFFFF),
    brandPress = Color(0xFFCFCFD4),
    onBrand = Color(0xFF1B1C1E),
    brandSubtle = Color(0xFF3B3C42),
    brandText = Color(0xFFF0F0F2),
    focus = Color(0xFFF0F0F2),
    hover = Color(0xFF2A2B2F),
    press = Color(0xFF36373C),
    danger = Color(0xFFFFB0A6),
    dangerSurface = Color(0xFF4A2825),
    unfinished = Ink(Color(0xFFF2D489), Color(0xFF453A1E)),
    development = Ink(Color(0xFFA6CFF5), Color(0xFF233C54)),
    inks = listOf(
        Ink(Color(0xFFFFB79D), Color(0xFF573426)),
        Ink(Color(0xFFD0BDFF), Color(0xFF43386C)),
        Ink(Color(0xFFFFB3D0), Color(0xFF592E45)),
        Ink(Color(0xFFC6DE93), Color(0xFF3B4824)),
        Ink(Color(0xFF8ADFD1), Color(0xFF1D4C45)),
        Ink(Color(0xFFDEC7B4), Color(0xFF4A3D33)),
        Ink(Color(0xFFEBB5F5), Color(0xFF522F5A)),
    ),
)

/**
 * The color of each project of [ids], out of [count]. It depends only on the projects there are, so every device
 * shows the same one, and none is repeated while there are free colors. The ones in [chosen] are kept.
 */
internal fun inkIndexes(ids: List<String>, count: Int, chosen: Map<String, Int> = emptyMap()): Map<String, Int> {
    val free = MutableList(count) { it !in chosen.values }
    return chosen + (ids - chosen.keys).sorted().associateWith { id ->
        if (free.none { it }) free.fill(true)
        var index = id.hashCode().mod(count)
        while (!free[index]) index = (index + 1) % count
        free[index] = false
        index
    }
}

/** The color of each project by its id. */
internal fun projectInks(projects: List<IdeaProject>, colors: NotebookColors): Map<String, Ink> =
    inkIndexes(
        projects.map(IdeaProject::id), colors.inks.size,
        chosen = projects.mapNotNull { project -> project.color?.let { project.id to it.ordinal } }.toMap(),
    ).mapValues { colors.inks[it.value] }

private val LocalColors = staticCompositionLocalOf { Day }
internal val notebookColors: NotebookColors
    @Composable get() = LocalColors.current

@Composable
internal fun NotebookTheme(
    appearance: Appearance = Appearance.System,
    /** Receives whether the app is dark, for what is drawn by the system around it. */
    onDark: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    LaunchedEffect(dark) { onDark(dark) }
    CompositionLocalProvider(LocalColors provides if (dark) Night else Day, content = content)
}

internal enum class TextRole(size: Int, line: Int, weight: FontWeight) {
    Page(32, 40, FontWeight.Bold),
    Section(24, 31, FontWeight.Bold),
    Card(17, 23, FontWeight.SemiBold),
    Brand(19, 25, FontWeight.Bold),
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
