package com.eldianel.listesnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.eldianel.listesnotes.MainViewModel
import com.eldianel.listesnotes.UnlockRequest
import com.eldianel.listesnotes.data.displayTitle
import com.eldianel.listesnotes.security.NoteCrypto
import javax.crypto.Cipher

@Composable
private fun CodeField(value: String, label: String, modifier: Modifier = Modifier, error: String? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) =
    OutlinedTextField(
        value, { onChange(it.filter(Char::isDigit).take(NoteCrypto.MAX_CODE)) }, modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
    )

@Composable
fun NewCodeDialog(changing: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val valid = first.length >= NoteCrypto.MIN_CODE && first == second
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (changing) "Changer le code" else "Verrouiller la note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choisissez un code de 4 à 12 chiffres. Si vous l'oubliez, seule une empreinte déjà enregistrée sur ce téléphone pourra ouvrir la note.")
                CodeField(first, "Code", Modifier.focusRequester(focus)) { first = it }
                CodeField(
                    second, "Code, une deuxième fois",
                    error = if (second.length >= first.length && second.isNotEmpty() && second != first) "Les deux codes sont différents." else null,
                    onDone = { if (valid) onSave(first) },
                ) { second = it }
            }
        },
        confirmButton = { TextButton({ onSave(first) }, enabled = valid) { Text(if (changing) "Changer" else "Verrouiller") } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

@Composable
fun UnlockDialog(vm: MainViewModel, request: UnlockRequest) {
    val activity = LocalContext.current as? FragmentActivity
    var code by remember(request.note.id) { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    fun fingerprint() {
        val cipher = vm.startFingerprint() ?: return
        activity?.askFingerprint(request.note.displayTitle, cipher, vm::finishFingerprint)
    }
    LaunchedEffect(request.note.id) { if (request.fingerprint) fingerprint() }

    if (importing) {
        ImportKeyDialog({ importing = false }, vm::importSecurityKey)
        return
    }
    AlertDialog(
        onDismissRequest = vm::cancelUnlock,
        title = { Text(request.note.displayTitle) },
        text = {
            if (request.missingSecret) Text(
                "Cette note a été verrouillée sur un autre téléphone. Saisissez une fois la clé de sécurité de ce téléphone pour pouvoir l'ouvrir ici."
            ) else Column {
                CodeField(code, "Code", error = request.error, onDone = { vm.unlockWithCode(code) }) { code = it }
                if (request.fingerprint) TextButton(::fingerprint) { Text("Utiliser l'empreinte") }
            }
        },
        confirmButton = {
            if (request.missingSecret) TextButton({ importing = true }) { Text("Saisir la clé") }
            else TextButton({ vm.unlockWithCode(code) }, enabled = !request.busy && code.length >= NoteCrypto.MIN_CODE) {
                Text(if (request.busy) "Vérification…" else "Ouvrir")
            }
        },
        dismissButton = { TextButton(vm::cancelUnlock) { Text("Annuler") } },
    )
}

private fun FragmentActivity.askFingerprint(title: String, cipher: Cipher, onApproved: (Cipher?) -> Unit) {
    val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
        // En cas d'annulation ou d'échec, la saisie du code reste affichée.
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) =
            onApproved(result.cryptoObject?.cipher)
    })
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Ouvrir la note")
            .setSubtitle(title)
            .setNegativeButtonText("Utiliser le code")
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setConfirmationRequired(false)
            .build(),
        BiometricPrompt.CryptoObject(cipher),
    )
}

@Composable
fun SecurityKeyDialog(key: String, onDone: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Votre clé de sécurité") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Notez cette clé et gardez-la hors du téléphone et du NAS. Avec le code, elle permet d'ouvrir vos notes verrouillées sur un nouveau téléphone. Sans elle, elles y seraient illisibles.")
                SelectionContainer {
                    Text(key.take(19) + "\n" + key.drop(20), fontFamily = FontFamily.Monospace, fontSize = 19.sp, color = MaterialTheme.colorScheme.primary)
                }
                Text("Vous la retrouverez dans les paramètres.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onDone) { Text("C'est noté") } },
        dismissButton = {
            TextButton({
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Clé de sécurité", key))
            }) { Text("Copier") }
        },
    )
}

@Composable
fun ImportKeyDialog(onDismiss: () -> Unit, onImport: (String) -> Boolean) {
    var text by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clé d'un autre téléphone") },
        text = {
            OutlinedTextField(
                text, { text = it; wrong = false }, Modifier.fillMaxWidth(),
                label = { Text("Clé de sécurité") }, isError = wrong,
                supportingText = { Text(if (wrong) "Cette clé n'est pas valide. Vérifiez chaque caractère." else "7 groupes de 4 caractères") },
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            )
        },
        confirmButton = { TextButton({ if (onImport(text)) onDismiss() else wrong = true }) { Text("Ajouter") } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}
