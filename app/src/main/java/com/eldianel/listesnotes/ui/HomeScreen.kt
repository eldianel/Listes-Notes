package com.eldianel.listesnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eldianel.listesnotes.MainViewModel
import com.eldianel.listesnotes.R
import com.eldianel.listesnotes.Screen
import com.eldianel.listesnotes.data.Note
import com.eldianel.listesnotes.data.NoteType
import com.eldianel.listesnotes.data.SortMode
import com.eldianel.listesnotes.data.ViewMode
import com.eldianel.listesnotes.data.displayTitle
import com.eldianel.listesnotes.data.searchNotes
import com.eldianel.listesnotes.data.shortTitle
import com.eldianel.listesnotes.data.sortNotes
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel) {
    val settings = LocalSettings.current
    val all by vm.store.notes.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val notes = remember(all, settings.sort, query) {
        sortNotes(searchNotes(all.values.filter { !it.deleted }, query), settings.sort)
    }
    var toDelete by remember { mutableStateOf<Note?>(null) }
    fun stopSearch() { searching = false; query = "" }
    BackHandler(searching) { stopSearch() }
    StatusBarFor(MaterialTheme.colorScheme.background)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Listes & Notes", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton({ vm.sync() }, enabled = !vm.syncing) {
                        if (vm.syncing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        else Icon(painterResource(R.drawable.ic_sync), "Synchroniser")
                    }
                    IconButton({ vm.go(Screen.SETTINGS) }) { Icon(Icons.Default.Settings, "Paramètres") }
                },
            )
        },
        floatingActionButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SmallFloatingActionButton(
                    onClick = { if (searching) stopSearch() else searching = true },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Icon(if (searching) Icons.Default.Close else Icons.Default.Search,
                        if (searching) "Fermer la recherche" else "Rechercher")
                }
                Spacer(Modifier.width(14.dp))
                CreateButton(vm)
            }
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            if (searching) SearchField(query) { query = it }
            else Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Choice(R.drawable.ic_sort, SortMode.entries, settings.sort, { it.label }) { s -> vm.settings.update { it.copy(sort = s) } }
                Choice(R.drawable.ic_view, ViewMode.entries, settings.view, { it.label }) { v -> vm.settings.update { it.copy(view = v) } }
            }
            when {
                !vm.loaded -> Unit
                notes.isEmpty() -> Text(
                    if (query.isNotBlank()) "Aucune note ne contient « ${query.trim()} »."
                    else "Aucune note pour l'instant.\nTouchez + pour créer un mémo ou une liste.",
                    Modifier.fillMaxWidth().padding(32.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                else -> NoteGrid(notes, settings.view, padding.calculateBottomPadding(), vm::open) { toDelete = it }
            }
        }
    }

    toDelete?.let { note ->
        ConfirmDialog(
            "Supprimer « ${note.displayTitle} » ?",
            "La note sera supprimée de ce téléphone et, à la prochaine synchronisation, du NAS.",
            "Supprimer", { toDelete = null },
        ) { vm.delete(note.id) }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        query, onChange,
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(focus),
        placeholder = { Text("Rechercher un mémo ou une liste") },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        singleLine = true,
    )
}

@Composable
private fun CreateButton(vm: MainViewModel) {
    var menu by remember { mutableStateOf(false) }
    Box {
        FloatingActionButton(
            { menu = true }, Modifier.size(64.dp),
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
        ) { Icon(Icons.Default.Add, "Créer une note", Modifier.size(32.dp)) }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Nouvelle liste") }, { menu = false; vm.create(NoteType.LIST) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_list), null) })
            DropdownMenuItem({ Text("Nouveau mémo") }, { menu = false; vm.create(NoteType.MEMO) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_note), null) })
        }
    }
}

@Composable
private fun <T> Choice(icon: Int, options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        TextButton({ menu = true }) {
            Icon(painterResource(icon), null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label(selected))
        }
        DropdownMenu(menu, { menu = false }) {
            options.forEach { o ->
                DropdownMenuItem(
                    { Text(label(o), fontWeight = if (o == selected) FontWeight.Bold else FontWeight.Normal) },
                    { menu = false; onPick(o) },
                )
            }
        }
    }
}

@Composable
private fun NoteGrid(notes: List<Note>, view: ViewMode, bottom: androidx.compose.ui.unit.Dp, onOpen: (Note) -> Unit, onDelete: (Note) -> Unit) {
    val columns = when (view) { ViewMode.SMALL_GRID -> 3; ViewMode.LARGE_GRID -> 2; else -> 1 }
    val gap = if (view == ViewMode.SHORT) 6.dp else 10.dp
    LazyVerticalGrid(
        GridCells.Fixed(columns), Modifier.fillMaxSize(), rememberLazyGridState(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottom + 100.dp),
        horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        items(notes, key = { it.id }) { note -> NoteCard(note, view, { onOpen(note) }, { onDelete(note) }) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCard(note: Note, view: ViewMode, onOpen: () -> Unit, onDelete: () -> Unit) {
    val settings = LocalSettings.current
    val banner = Color(settings.color(note.color))
    val small = view == ViewMode.SMALL_GRID
    val grid = small || view == ViewMode.LARGE_GRID
    val text = (settings.fontSize.textSp - if (small) 4 else 2).sp
    // Dans les grilles, le bandeau réserve deux lignes pour que tous les blocs soient alignés.
    val titleSize = if (small) text else settings.fontSize.textSp.sp
    val bannerHeight = with(LocalDensity.current) { (titleSize * 2.5f).toDp() } + 12.dp
    var menu by remember { mutableStateOf(false) }
    Box {
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 1.dp) {
            Column(
                Modifier.fillMaxWidth().combinedClickable(
                    onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "Options de la note",
                )
            ) {
                Row(
                    Modifier.fillMaxWidth().background(banner)
                        .heightIn(min = if (grid) bannerHeight else if (view == ViewMode.SHORT) 48.dp else 36.dp)
                        .padding(horizontal = if (small) 8.dp else 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink = readableOn(banner)
                    if (!small) {
                        Icon(painterResource(if (note.type == NoteType.LIST) R.drawable.ic_list else R.drawable.ic_note),
                            if (note.type == NoteType.LIST) "Liste" else "Mémo", Modifier.size(18.dp), tint = ink)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (view == ViewMode.DETAIL) note.displayTitle else note.shortTitle,
                        Modifier.weight(1f), color = ink, fontWeight = FontWeight.SemiBold,
                        fontSize = titleSize, lineHeight = titleSize * 1.25f,
                        maxLines = if (grid) 2 else 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (note.isLocked) Icon(Icons.Default.Lock, "Verrouillé", Modifier.size(if (small) 15.dp else 18.dp), tint = ink)
                }
                if (view != ViewMode.SHORT) {
                    val lines = when (view) { ViewMode.DETAIL -> 2; ViewMode.SMALL_GRID -> 5; else -> 8 }
                    Text(
                        if (note.isLocked) AnnotatedString("Contenu verrouillé") else preview(note, lines),
                        Modifier.padding(horizontal = if (small) 8.dp else 12.dp, vertical = 8.dp),
                        fontSize = text, lineHeight = text * 1.35f,
                        fontStyle = if (note.isLocked) FontStyle.Italic else null,
                        minLines = if (view == ViewMode.DETAIL) 1 else lines, maxLines = lines,
                        overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (view == ViewMode.DETAIL) Text(
                    "Modifié le ${dateFormat.format(Date(note.modifiedAt))}",
                    Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Ouvrir") }, { menu = false; onOpen() })
            DropdownMenuItem({ Text("Supprimer") }, { menu = false; onDelete() })
        }
    }
}

private val dateFormat = DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, Locale.FRANCE)

private fun preview(note: Note, lines: Int): AnnotatedString {
    val c = note.content ?: return AnnotatedString("")
    if (note.type == NoteType.MEMO) return AnnotatedString(c.text.trim().take(600))
    return buildAnnotatedString {
        c.items.take(lines).forEachIndexed { i, item ->
            if (i > 0) append('\n')
            append("• ")
            val start = length
            append(item.text.take(200))
            if (item.done) addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
        }
    }
}
