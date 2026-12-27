package com.eldianel.listesnotes.ui

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eldianel.listesnotes.MainViewModel
import com.eldianel.listesnotes.NoteEditor
import com.eldianel.listesnotes.R
import com.eldianel.listesnotes.data.NoteType

@Composable
fun EditorScreen(vm: MainViewModel, editor: NoteEditor) {
    BackHandler { vm.back() }
    val banner = Color(LocalSettings.current.color(editor.note.color))
    StatusBarFor(banner)

    // Pas de capture ni d'aperçu dans les applications récentes pour une note verrouillée.
    val window = LocalActivity.current?.window
    val locked = editor.note.isLocked
    DisposableEffect(window, locked) {
        if (locked) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        EditorBar(vm, editor, banner)
        Box(Modifier.weight(1f).navigationBarsPadding().imePadding()) {
            if (editor.note.type == NoteType.LIST) ListBody(editor, vm::say) else MemoBody(editor)
        }
    }
}

@Composable
private fun EditorBar(vm: MainViewModel, editor: NoteEditor, banner: Color) {
    val ink = readableOn(banner)
    val note = editor.note
    var menu by remember { mutableStateOf(false) }
    var colors by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmUnlock by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(
            Modifier.fillMaxWidth().background(banner).statusBarsPadding().heightIn(min = 60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton { vm.back() }
            val style = TextStyle(color = ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            var title by remember(editor) { mutableStateOf(note.title) }
            BasicTextField(
                title, { title = it; editor.setTitle(it) },
                Modifier.weight(1f).padding(vertical = 12.dp).semantics { contentDescription = "Titre" },
                textStyle = style, singleLine = true, cursorBrush = SolidColor(ink),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                decorationBox = { field ->
                    Box {
                        if (title.isEmpty()) Text(
                            if (note.type == NoteType.LIST) "Titre de la liste" else "Titre du mémo",
                            style = style.copy(color = ink.copy(alpha = 0.75f)),
                        )
                        field()
                    }
                },
            )
            IconButton({ colors = true }) { Icon(painterResource(R.drawable.ic_palette), "Couleur du bandeau") }
            IconButton({ if (note.isLocked) menu = true else code = true }) {
                if (note.isLocked) Icon(Icons.Default.Lock, "Verrouillé")
                else Icon(painterResource(R.drawable.ic_lock_open), "Verrouiller")
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Plus d'options") }
                DropdownMenu(menu, { menu = false }) {
                    if (note.isLocked) {
                        DropdownMenuItem({ Text("Changer le code") }, { menu = false; code = true })
                        DropdownMenuItem({ Text("Retirer le verrou") }, { menu = false; confirmUnlock = true })
                    } else DropdownMenuItem({ Text("Verrouiller") }, { menu = false; code = true })
                    DropdownMenuItem({ Text("Supprimer") }, { menu = false; confirmDelete = true })
                }
            }
        }
    }

    if (colors) AlertDialog(
        onDismissRequest = { colors = false },
        title = { Text("Couleur du bandeau") },
        text = { PaletteGrid(LocalSettings.current.palette, note.color) { editor.setColor(it); colors = false } },
        confirmButton = { TextButton({ colors = false }) { Text("Fermer") } },
    )
    if (code) NewCodeDialog(note.isLocked, { code = false }) { code = false; vm.setCode(it) }
    if (confirmDelete) ConfirmDialog(
        if (note.type == NoteType.LIST) "Supprimer cette liste ?" else "Supprimer ce mémo ?",
        "La note sera supprimée de ce téléphone et, à la prochaine synchronisation, du NAS.",
        "Supprimer", { confirmDelete = false },
    ) { vm.delete(note.id) }
    if (confirmUnlock) ConfirmDialog(
        "Retirer le verrou ?", "Le contenu ne sera plus chiffré, ni sur ce téléphone ni sur le NAS.",
        "Retirer", { confirmUnlock = false },
    ) { vm.removeLock() }
}
