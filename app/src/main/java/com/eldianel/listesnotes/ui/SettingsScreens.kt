package com.eldianel.listesnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.eldianel.listesnotes.BuildConfig
import com.eldianel.listesnotes.MainViewModel
import com.eldianel.listesnotes.Screen
import com.eldianel.listesnotes.settings.DefaultPalette
import com.eldianel.listesnotes.settings.SizeOption
import com.eldianel.listesnotes.sync.WebDavConfig
import com.eldianel.listesnotes.sync.parseServerUrl
import java.text.DateFormat
import java.util.Date
import java.util.Locale

const val GITHUB_URL = "https://github.com/eldianel/Listes-Notes"

@Composable
private fun Page(title: String, vm: MainViewModel, content: @Composable ColumnScope.() -> Unit) {
    BackHandler { vm.back() }
    StatusBarFor(MaterialTheme.colorScheme.background)
    Scaffold(topBar = { PageBar(title) { vm.back() } }) { padding ->
        Column(
            Modifier.padding(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState())
                .padding(PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)),
            content = content,
        )
    }
}

@Composable
private fun Section(title: String) = Text(
    title, Modifier.padding(top = 24.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun LinkRow(title: String, detail: String? = null, onClick: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Segments(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) =
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(value == selected, { onPick(value) }, SegmentedButtonDefaults.itemShape(i, options.size)) { Text(label) }
        }
    }

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s = LocalSettings.current
    var importing by remember { mutableStateOf(false) }
    val sizes = SizeOption.entries.map { it to it.label }
    Page("Paramètres", vm) {
        Section("Sauvegarde en ligne")
        LinkRow(
            if (s.nas == null) "Connecter mon NAS" else "Mon NAS",
            s.nas?.let { "${it.user} · ${it.url}" } ?: "Aucun compte connecté",
        ) { vm.go(Screen.NAS) }
        Row(
            Modifier.fillMaxWidth().toggleable(s.autoSync, role = Role.Switch) { on -> vm.settings.update { it.copy(autoSync = on) } }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Synchroniser au lancement de l'application", Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
            Switch(s.autoSync, null)
        }
        s.lastSync?.let {
            Text("Dernière synchronisation : ${DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, Locale.FRANCE).format(Date(it))}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Section("Thème")
        Segments(listOf(false to "Clair", true to "Sombre"), isDark(s)) { d -> vm.settings.update { it.copy(dark = d) } }
        Section("Taille de police")
        Segments(sizes, s.fontSize) { v -> vm.settings.update { it.copy(fontSize = v) } }
        Section("Taille des éléments des listes")
        Segments(sizes, s.itemSize) { v -> vm.settings.update { it.copy(itemSize = v) } }

        Section("Personnalisation")
        LinkRow("Couleurs des listes et mémos", "Modifier les 21 couleurs") { vm.go(Screen.COLORS) }

        Section("Notes verrouillées")
        LinkRow("Voir ma clé de sécurité", "À noter pour ouvrir vos notes sur un nouveau téléphone") { vm.showSecurityKey() }
        LinkRow("Saisir la clé d'un autre téléphone") { importing = true }

        Section("À propos")
        LinkRow("Info sur l'appli") { vm.go(Screen.INFO) }
    }
    if (importing) ImportKeyDialog({ importing = false }, vm::importSecurityKey)
}

@Composable
fun NasScreen(vm: MainViewModel) {
    val account = LocalSettings.current.nas
    var url by rememberSaveable { mutableStateOf(account?.url ?: "") }
    var user by rememberSaveable { mutableStateOf(account?.user ?: "") }
    var folder by rememberSaveable { mutableStateOf(account?.folder ?: "home/ListesNotes") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val saved = remember(account) { if (account == null) null else vm.settings.nasConfig() }
    Page("Mon NAS", vm) {
        Text(
            "Sur votre NAS Synology, installez le paquet « WebDAV Server » et activez HTTPS (port 5006 par défaut).",
            Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val uri = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false)
            OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Adresse du NAS") },
                placeholder = { Text("https://mon-nas.synology.me:5006") }, singleLine = true, keyboardOptions = uri,
                supportingText = if (parseServerUrl(url)?.isHttps == false) {
                    { Text("Sans HTTPS, votre mot de passe circule en clair sur le réseau.", color = MaterialTheme.colorScheme.error) }
                } else null)
            OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), label = { Text("Nom d'utilisateur") }, singleLine = true, keyboardOptions = uri)
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Mot de passe") }, singleLine = true,
                placeholder = saved?.let { { Text("Inchangé") } },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(folder, { folder = it }, Modifier.fillMaxWidth(), label = { Text("Dossier") }, singleLine = true, keyboardOptions = uri,
                supportingText = { Text("Commence par un dossier partagé du NAS. « home » est votre dossier personnel.") })
        }
        // Le mot de passe enregistré n'est réutilisé que pour le même serveur.
        val secret = password.ifEmpty { saved?.takeIf { it.url == url.trim() && it.user == user.trim() }?.password.orEmpty() }
        Button(
            {
                vm.connect(WebDavConfig(url.trim(), user.trim(), secret, folder.trim(), account?.takeIf { it.url == url.trim() }?.trustedCert))
            },
            Modifier.fillMaxWidth().padding(top = 16.dp),
            enabled = !vm.syncing && url.isNotBlank() && user.isNotBlank() && secret.isNotEmpty() && folder.isNotBlank(),
        ) { Text(if (vm.syncing) "Connexion…" else "Connecter et synchroniser") }
        if (account != null) TextButton({ confirm = true }, Modifier.fillMaxWidth()) { Text("Déconnecter ce NAS") }
    }
    if (confirm) ConfirmDialog("Déconnecter le NAS ?", "Les notes restent sur ce téléphone et sur le NAS, mais ne seront plus synchronisées.",
        "Déconnecter", { confirm = false }) { vm.disconnect() }
}

@Composable
fun CertificateDialog(vm: MainViewModel) {
    val c = vm.certificate ?: return
    AlertDialog(
        onDismissRequest = vm::refuseCertificate,
        title = { Text(if (c.changed) "Le certificat du NAS a changé" else "Certificat non reconnu") },
        text = {
            Text(
                (if (c.changed) "Ce n'est pas le certificat que vous aviez approuvé. C'est normal s'il vient d'être renouvelé ; sinon, refusez.\n\n"
                else "C'est courant avec un NAS personnel. N'acceptez que si vous êtes sur votre propre réseau, ou si l'empreinte correspond à celle du certificat du NAS.\n\n") +
                    "Empreinte SHA-256 :\n${c.fingerprint}"
            )
        },
        confirmButton = { TextButton(vm::trustCertificate) { Text("Approuver") } },
        dismissButton = { TextButton(vm::refuseCertificate) { Text("Refuser") } },
    )
}

@Composable
fun ColorsScreen(vm: MainViewModel) {
    val s = LocalSettings.current
    var editing by remember { mutableStateOf<Int?>(null) }
    var reset by remember { mutableStateOf(false) }
    Page("Couleurs", vm) {
        Text("Touchez une couleur pour la modifier. Les notes qui l'utilisent changent aussi.",
            Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        PaletteGrid(s.palette, null) { editing = it }
        TextButton({ reset = true }, Modifier.padding(top = 16.dp), enabled = s.palette != DefaultPalette) { Text("Rétablir les couleurs d'origine") }
    }
    editing?.let { i ->
        ColorDialog(s.palette[i], { editing = null }) { c ->
            vm.settings.update { it.copy(palette = it.palette.toMutableList().apply { set(i, c) }) }
            editing = null
        }
    }
    if (reset) ConfirmDialog("Rétablir les couleurs d'origine ?", "Vos 21 couleurs personnalisées seront remplacées.",
        "Rétablir", { reset = false }) { vm.settings.update { it.copy(palette = DefaultPalette) } }
}

@Composable
private fun ColorDialog(initial: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val color = Color.hsv(hue.coerceIn(0f, 360f), sat, value)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier la couleur") },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(10.dp)).background(color), Alignment.Center) {
                    Text("Titre de la note", color = readableOn(color), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(12.dp))
                @Composable
                fun Setting(label: String, v: Float, max: Float, onChange: (Float) -> Unit) {
                    Text(label, style = MaterialTheme.typography.labelLarge)
                    Slider(v, onChange, Modifier.semantics { contentDescription = label }, valueRange = 0f..max)
                }
                Setting("Teinte", hue, 360f) { hue = it }
                Setting("Intensité", sat, 1f) { sat = it }
                Setting("Luminosité", value, 1f) { value = it }
            }
        },
        confirmButton = { TextButton({ onSave(color.toArgb()) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun InfoScreen(vm: MainViewModel) {
    val links = LocalUriHandler.current
    Page("Info sur l'appli", vm) {
        Section("Version")
        Text(BuildConfig.VERSION_NAME, style = MaterialTheme.typography.bodyLarge)
        Section("Code source")
        LinkRow("Page GitHub de l'application", GITHUB_URL) {
            runCatching { links.openUri(GITHUB_URL) }.onFailure { vm.say("Aucun navigateur pour ouvrir le lien.") }
        }
    }
}
