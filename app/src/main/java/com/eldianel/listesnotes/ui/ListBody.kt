package com.eldianel.listesnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eldianel.listesnotes.NoteEditor
import com.eldianel.listesnotes.R
import com.eldianel.listesnotes.data.ListItem
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** Élément en cours de saisie : modification de [id], ou ajout juste après s'il s'agit d'une insertion. */
private data class ItemDialog(val id: String, val insert: Boolean, val text: String)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListBody(editor: NoteEditor, say: (String) -> Unit) {
    val items = editor.content.items
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to -> editor.moveItem(from.index, to.index) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<ItemDialog?>(null) }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), listState, contentPadding = PaddingValues(vertical = 4.dp)) {
            itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                ReorderableItem(reorder, key = item.id) { dragging ->
                    Surface(
                        color = if (dragging) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        shadowElevation = if (dragging) 6.dp else 0.dp,
                    ) {
                        Column {
                            ItemRow(
                                item,
                                handle = Modifier.draggableHandle(),
                                onToggle = { editor.toggleItem(item.id) },
                                onEdit = { dialog = ItemDialog(item.id, insert = false, text = item.text) },
                                onDelete = { editor.removeItem(item.id) },
                                onInsert = { dialog = ItemDialog(item.id, insert = true, text = "") },
                                onCopy = {
                                    context.getSystemService(ClipboardManager::class.java)
                                        .setPrimaryClip(ClipData.newPlainText("Élément", item.text))
                                    // Android 13 et suivants affichent déjà leur propre confirmation.
                                    if (Build.VERSION.SDK_INT < 33) say("Texte copié.")
                                },
                                onUp = if (index > 0) ({ editor.moveItem(index, index - 1) }) else null,
                                onDown = if (index < items.lastIndex) ({ editor.moveItem(index, index + 1) }) else null,
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        }
                    }
                }
            }
            if (items.isEmpty()) item {
                Text("La liste est vide. Ajoutez un premier élément ci-dessous.",
                    Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AddRow(autoFocus = editor.isNew && items.isEmpty()) {
            editor.addItem(it)
            scope.launch { listState.animateScrollToItem(editor.content.items.lastIndex.coerceAtLeast(0)) }
        }
    }

    dialog?.let { d ->
        ItemTextDialog(if (d.insert) "Insérer en dessous" else "Modifier l'élément", d.text, { dialog = null }) { text ->
            if (d.insert) editor.insertAfter(d.id, text) else editor.editItem(d.id, text)
            dialog = null
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(
    item: ListItem, handle: Modifier, onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit,
    onInsert: () -> Unit, onCopy: () -> Unit, onUp: (() -> Unit)?, onDown: (() -> Unit)?,
) {
    val size = LocalSettings.current.itemSize
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f)
                .combinedClickable(
                    onClickLabel = if (item.done) "Ne plus rayer" else "Rayer", onClick = onToggle,
                    onLongClickLabel = "Options de l'élément", onLongClick = { menu = true },
                )
                .semantics {
                    stateDescription = if (item.done) "Rayé" else "À faire"
                    customActions = listOfNotNull(
                        onUp?.let { CustomAccessibilityAction("Monter") { it(); true } },
                        onDown?.let { CustomAccessibilityAction("Descendre") { it(); true } },
                    )
                }
                .heightIn(min = (size.textSp + 2 * size.rowPaddingDp + 6).dp)
                .padding(start = 18.dp, top = size.rowPaddingDp.dp, bottom = size.rowPaddingDp.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                item.text, fontSize = size.textSp.sp, lineHeight = (size.textSp * 1.3).sp,
                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Éditer") }, { menu = false; onEdit() })
                DropdownMenuItem({ Text("Supprimer") }, { menu = false; onDelete() })
                DropdownMenuItem({ Text("Insérer en bas") }, { menu = false; onInsert() })
                DropdownMenuItem({ Text("Copier le texte") }, { menu = false; onCopy() })
            }
        }
        Box(handle.size(width = 52.dp, height = 44.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_drag), "Déplacer", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AddRow(autoFocus: Boolean, onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) focus.requestFocus() }
    fun add() {
        if (text.isNotBlank()) onAdd(text)
        text = ""
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 4.dp) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { text = it }, Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text("Ajouter un élément") }, singleLine = true,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                // Sans fermer le clavier, pour enchaîner les ajouts.
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            FilledIconButton(::add, Modifier.padding(start = 8.dp).size(48.dp), enabled = text.isNotBlank()) {
                Icon(Icons.Default.Add, "Ajouter")
            }
        }
    }
}

@Composable
private fun ItemTextDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value, { value = it }, Modifier.fillMaxWidth().focusRequester(focus), maxLines = 6,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = { TextButton({ onSave(value.text) }, enabled = value.text.isNotBlank()) { Text("Enregistrer") } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}
