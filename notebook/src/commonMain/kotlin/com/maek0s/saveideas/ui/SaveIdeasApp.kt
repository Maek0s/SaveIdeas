package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.filterIdeas
import kotlin.time.Instant
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
fun SaveIdeasApp(notebook: IdeaNotebook) {
    val model = remember(notebook) { NotebookModel(notebook) }
    val state by model.state.collectAsState()
    val scope = rememberCoroutineScope()
    var favorites by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    val create = { model.clearError(); editorId = "" }
    val ideas = state.ideas.orEmpty()
    val filtered = remember(ideas, query, favorites) { filterIdeas(ideas, query, favorites) }
    val favoriteCount = remember(ideas) { ideas.count(Idea::favorite) }
    LaunchedEffect(model) { model.load() }

    NotebookTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val wide = maxWidth >= 900.dp
                val navigate: (Boolean) -> Unit = { favorites = it; query = "" }
                Row(Modifier.fillMaxSize()) {
                    if (wide) {
                        Sidebar(true, favorites, ideas.size, favoriteCount, navigate)
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (!wide) {
                            Sidebar(false, favorites, ideas.size, favoriteCount, navigate)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                            val gap = if (wide) 32.dp else 16.dp
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(235.dp),
                                modifier = Modifier.widthIn(max = 1240.dp).fillMaxSize(),
                                contentPadding = PaddingValues(start = gap, end = gap, top = gap, bottom = 32.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Hero(wide, state.ideas != null && !state.busy, create)
                                }
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    CollectionHeader(favorites, state.ideas?.let { filtered.size }, query) { query = it }
                                }
                                if (state.error != null && editorId == null) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        Column {
                                            Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                                            if (state.ideas == null) {
                                                TextButton(onClick = { scope.launch { model.load() } }) { Text("Volver a intentar") }
                                            }
                                        }
                                    }
                                }
                                if (state.ideas == null && state.error == null) {
                                    item(span = { GridItemSpan(maxLineSpan) }) { Text("Abriendo el cuaderno…") }
                                } else if (state.ideas != null && filtered.isEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        EmptyNotebook(query.isNotBlank(), favorites, !state.busy, create)
                                    }
                                }
                                items(filtered, key = Idea::id) { idea ->
                                    IdeaCard(idea, !state.busy, onOpen = {
                                        model.clearError()
                                        editorId = idea.id
                                    }, onFavorite = { scope.launch { model.toggleFavorite(idea.id) } })
                                }
                            }
                        }
                    }
                }
            }
        }
        val selected = ideas.find { it.id == editorId }
        if (editorId == "" || selected != null) {
            key(editorId) {
                IdeaEditor(selected, state.busy, state.error, onClose = {
                    model.clearError()
                    editorId = null
                }, onSave = { draft ->
                    scope.launch { if (model.save(draft, selected?.id)) editorId = null }
                }, onDelete = selected?.let { idea ->
                    { scope.launch { if (model.delete(idea.id)) editorId = null }; Unit }
                })
            }
        }
    }
}

@Composable
private fun Sidebar(
    wide: Boolean,
    favorites: Boolean,
    total: Int,
    starred: Int,
    navigate: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val frame = if (wide) Modifier.width(224.dp).fillMaxHeight() else Modifier.fillMaxWidth()
    Column(frame.background(colors.surfaceVariant).padding(if (wide) 20.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.primary), contentAlignment = Alignment.Center) {
                Mark(Glyph.Feather, colors.onPrimary, Modifier.size(31.dp))
            }
            Column {
                Text("SaveIdeas", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Cuaderno creativo", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
        if (wide) Spacer(Modifier.height(9.dp))
        val links: @Composable () -> Unit = {
            NavItem("Todas las ideas", total, Glyph.Book, !favorites) { navigate(false) }
            NavItem("Favoritas", starred, Glyph.Star, favorites) { navigate(true) }
        }
        if (wide) Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = { links() })
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { links() }
        if (wide) {
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(colors.primary))
                Text("Guardado en este dispositivo", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NavItem(label: String, count: Int, glyph: Glyph, selected: Boolean, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val color = if (selected) colors.onPrimaryContainer else colors.onSurface
    Row(
        Modifier.widthIn(min = 124.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.primaryContainer else colors.surfaceVariant)
            .selectable(selected, role = Role.Tab, onClick = click).padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mark(glyph, color, Modifier.size(18.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelLarge)
        Text(count.toString(), color = color, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Hero(wide: Boolean, enabled: Boolean, create: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    FlowRow(
        Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(colors.surface, colors.surfaceContainer)))
            .border(1.dp, colors.outlineVariant, shape).padding(if (wide) 34.dp else 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        itemVerticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.widthIn(max = 510.dp).padding(end = 16.dp)) {
            Text(
                buildAnnotatedString {
                    append("Tu cuaderno ")
                    withStyle(SpanStyle(color = colors.primary, fontStyle = FontStyle.Italic)) { append("de ideas") }
                },
                Modifier.semantics { heading() },
                style = if (wide) MaterialTheme.typography.displayMedium else MaterialTheme.typography.displaySmall,
            )
            Spacer(Modifier.height(9.dp))
            Text("Un espacio para capturar lo que imaginas y retomarlo cuando quieras.", color = colors.onSurfaceVariant)
        }
        Button(onClick = create, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
            Mark(Glyph.Plus, colors.onPrimary, Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text("Nueva idea")
        }
    }
}

@Composable
private fun CollectionHeader(favorites: Boolean, count: Int?, query: String, search: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.padding(end = 12.dp)) {
            Text(if (favorites) "Favoritas" else "Todas las ideas", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            if (count != null) Text(if (count == 1) "1 idea" else "$count ideas", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(
            query, search, Modifier.widthIn(max = 300.dp), label = { Text("Buscar ideas o etiquetas") }, singleLine = true,
            shape = RoundedCornerShape(12.dp), leadingIcon = { Mark(Glyph.Search) },
            trailingIcon = if (query.isEmpty()) null else {
                { IconButton(onClick = { search("") }, modifier = Modifier.semantics { contentDescription = "Limpiar búsqueda" }) { Mark(Glyph.Close) } }
            },
        )
    }
}

@Composable
private fun EmptyNotebook(searching: Boolean, favorites: Boolean, enabled: Boolean, create: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 278.dp).clip(shape).background(colors.surface)
            .border(1.dp, colors.outlineVariant, shape).padding(horizontal = 18.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(68.dp).clip(RoundedCornerShape(22.dp)).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            val icon = if (searching) Glyph.Search else if (favorites) Glyph.Star else Glyph.Book
            Mark(icon, colors.primary, Modifier.size(31.dp))
        }
        Spacer(Modifier.height(16.dp))
        val title = when {
            searching -> "No hay coincidencias"
            favorites -> "Tus favoritas aparecerán aquí"
            else -> "Todo empieza con una idea"
        }
        val body = when {
            searching -> "Prueba con otro término o etiqueta."
            favorites -> "Marca con una estrella las ideas que quieras tener a mano."
            else -> "Una frase al vuelo o un proyecto entero. Guarda aquí lo que se te ocurra."
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, Modifier.widthIn(max = 370.dp), color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        if (!searching && !favorites) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = create, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Escribir mi primera idea")
                Spacer(Modifier.width(8.dp))
                Mark(Glyph.Arrow, colors.primary, Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun IdeaCard(idea: Idea, enabled: Boolean, onOpen: () -> Unit, onFavorite: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val date = remember(idea.updatedAt) {
        val local = Instant.fromEpochMilliseconds(idea.updatedAt).toLocalDateTime(TimeZone.currentSystemDefault())
        "${local.day}/${local.month.ordinal + 1}/${local.year}"
    }
    OutlinedCard(
        onClick = onOpen, enabled = enabled, shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 16.dp, top = 4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(date, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                IconToggleButton(
                    checked = idea.favorite, onCheckedChange = { onFavorite() }, enabled = enabled,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Favorita: ${idea.title}" },
                ) { Mark(Glyph.Star, colors.primary, filled = idea.favorite) }
            }
            Text(idea.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (idea.details.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(idea.details, color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (idea.tags.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val tags = idea.tags.take(4).toMutableList()
                    if (idea.tags.size > 4) tags.add("+${idea.tags.size - 4}")
                    tags.forEach {
                        Text(it, Modifier.clip(RoundedCornerShape(8.dp)).background(colors.primaryContainer).padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium, color = colors.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
