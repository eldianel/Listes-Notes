package com.eldianel.listesnotes.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Composable
fun BackButton(onClick: () -> Unit) = IconButton(onClick) {
    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageBar(title: String, onBack: () -> Unit) =
    TopAppBar(title = { Text(title) }, navigationIcon = { BackButton(onBack) })

/** Icônes de la barre d'état du téléphone lisibles sur la couleur [bar]. */
@Composable
fun StatusBarFor(bar: Color) {
    val window = (LocalContext.current as? Activity)?.window ?: return
    val view = LocalView.current
    val darkIcons = readableOn(bar) != Color.White
    SideEffect { WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = darkIcons }
}

/** Les 21 couleurs, en 3 rangées de 7. */
@Composable
fun PaletteGrid(palette: List<Int>, selected: Int?, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        palette.indices.chunked(7).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { i ->
                    val color = Color(palette[i])
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).heightIn(min = 36.dp)
                            .clip(CircleShape)
                            .clickable { onPick(i) }
                            .semantics {
                                contentDescription = "Couleur ${i + 1}"
                                this.selected = i == selected
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.padding(3.dp).aspectRatio(1f).clip(CircleShape).background(color)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        )
                        if (i == selected) Icon(Icons.Default.Check, null, Modifier.size(20.dp), tint = readableOn(color))
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
