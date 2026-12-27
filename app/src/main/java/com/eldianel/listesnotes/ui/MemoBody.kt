package com.eldianel.listesnotes.ui

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.eldianel.listesnotes.NoteEditor
import com.eldianel.listesnotes.R
import com.eldianel.listesnotes.data.RichText
import com.eldianel.listesnotes.data.TextStyleKind

@Composable
fun MemoBody(editor: NoteEditor) {
    val size = LocalSettings.current.fontSize.textSp.toFloat()
    val ink = MaterialTheme.colorScheme.onSurface.toArgb()
    val hintInk = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val pad = with(LocalDensity.current) { 18.dp.roundToPx() }
    var selection by remember { mutableStateOf(0 to 0) }
    var field by remember { mutableStateOf<MemoEditText?>(null) }

    Column(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { context ->
                MemoEditText(
                    context, editor.content,
                    onChange = { text, spans -> editor.replaceContent(editor.content.copy(text = text, spans = spans)) },
                    onSelection = { a, b -> selection = a to b },
                ).apply {
                    hint = "Écrivez votre mémo…"
                    setPadding(pad, pad, pad, pad)
                    setLineSpacing(0f, 1.2f)
                    field = this
                    if (editor.isNew && editor.content.isEmpty) post {
                        requestFocus()
                        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(this, 0)
                    }
                }
            },
            update = {
                it.textSize = size
                it.setTextColor(ink)
                it.setHintTextColor(hintInk)
            },
        )
        val (start, end) = selection
        AnimatedVisibility(start < end) { field?.let { FormatBar(editor, it, start, end) } }
    }
}

@Composable
private fun FormatBar(editor: NoteEditor, field: MemoEditText, start: Int, end: Int) {
    val spans = editor.content.spans
    var colors by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 6.dp) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            if (colors) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp)) {
                Swatch(MaterialTheme.colorScheme.onSurface, "Couleur normale") { field.color(null) }
                LocalSettings.current.palette.forEachIndexed { i, c ->
                    Swatch(Color(c), "Couleur ${i + 1}") { field.color(c) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                @Composable
                fun Style(kind: TextStyleKind, letter: String, label: String, style: TextStyle) =
                    FormatButton(label, RichText.isActive(spans, start, end, kind), { field.toggle(kind) }) {
                        Text(letter, style = style, fontSize = 20.sp)
                    }
                Style(TextStyleKind.BOLD, "G", "Gras", TextStyle(fontWeight = FontWeight.Black))
                Style(TextStyleKind.ITALIC, "I", "Italique", TextStyle(fontStyle = FontStyle.Italic))
                Style(TextStyleKind.UNDERLINE, "S", "Souligné", TextStyle(textDecoration = TextDecoration.Underline))
                Style(TextStyleKind.STRIKE, "ab", "Barré", TextStyle(textDecoration = TextDecoration.LineThrough))
                FormatButton("Couleur du texte", colors, { colors = !colors }) {
                    Icon(painterResource(R.drawable.ic_palette), null)
                }
            }
        }
    }
}

@Composable
private fun FormatButton(label: String, active: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.padding(horizontal = 3.dp).size(48.dp).clip(RoundedCornerShape(8.dp))
            .background(if (active) colors.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                selected = active
                role = Role.Button
                onClick { onClick(); true }
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Swatch(color: Color, label: String, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label }.padding(5.dp).clip(CircleShape).background(color)
        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
)
