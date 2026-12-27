package com.eldianel.listesnotes

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eldianel.listesnotes.data.Note
import com.eldianel.listesnotes.data.NoteContent
import com.eldianel.listesnotes.data.NoteType
import com.eldianel.listesnotes.data.newId
import com.eldianel.listesnotes.security.NoteCrypto
import com.eldianel.listesnotes.security.SecuritySecret
import com.eldianel.listesnotes.sync.SyncEngine
import com.eldianel.listesnotes.sync.SyncException
import com.eldianel.listesnotes.sync.SyncResult
import com.eldianel.listesnotes.sync.UntrustedCertificateException
import com.eldianel.listesnotes.sync.WebDavClient
import com.eldianel.listesnotes.sync.WebDavConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.crypto.Cipher

enum class Screen { HOME, EDITOR, SETTINGS, NAS, COLORS, INFO }

/** Demande de déverrouillage affichée à l'écran. */
data class UnlockRequest(
    val note: Note,
    val fingerprint: Boolean,
    val missingSecret: Boolean,
    val error: String? = null,
    val busy: Boolean = false,
)

data class CertificatePrompt(val config: WebDavConfig, val fingerprint: String, val changed: Boolean)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val store = app.store
    val settings = app.settings
    private val keyring = app.keyring
    private val fingerprints = app.fingerprints

    private val stack = mutableStateListOf(Screen.HOME)
    val screen get() = stack.last()

    var loaded by mutableStateOf(false)
        private set
    var editor by mutableStateOf<NoteEditor?>(null)
        private set
    var unlock by mutableStateOf<UnlockRequest?>(null)
        private set
    var syncing by mutableStateOf(false)
        private set
    var certificate by mutableStateOf<CertificatePrompt?>(null)
        private set
    /** Clé de sécurité à montrer à l'utilisateur. */
    var securityKey by mutableStateOf<String?>(null)
        private set

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private var failures = 0
    private var blockedUntil = 0L
    private var leftAt: Long? = null

    init {
        viewModelScope.launch {
            store.load()
            loaded = true
            if (settings.settings.value.autoSync && settings.settings.value.nas != null) sync(automatic = true)
        }
        viewModelScope.launch {
            store.writeFailed.collect { if (it) say("Enregistrement impossible : le téléphone est peut-être plein.") }
        }
    }

    fun say(message: String) { _messages.trySend(message) }

    // --- Navigation ---

    fun go(to: Screen) { if (screen != to) stack += to }

    fun back() {
        if (screen == Screen.EDITOR) closeEditor() else if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    // --- Notes ---

    fun create(type: NoteType) {
        val now = System.currentTimeMillis()
        val color = if (type == NoteType.LIST) 9 else 11
        openEditor(
            NoteEditor(
                store, Note(type = type, color = color, createdAt = now, modifiedAt = now, content = NoteContent()),
                NoteContent(), null, isNew = true,
            )
        )
    }

    fun open(note: Note) {
        val lock = note.lock
        if (lock == null) {
            openEditor(NoteEditor(store, note, note.content ?: NoteContent(), null, isNew = false))
        } else {
            unlock = UnlockRequest(
                note,
                fingerprint = fingerprints.canUnlock(lock.keyId),
                missingSecret = keyring.find(lock.secretId) == null,
            )
        }
    }

    private fun openEditor(e: NoteEditor) {
        store.setOpen(e.note.id, true)
        editor = e
        go(Screen.EDITOR)
    }

    private fun closeEditor() {
        val e = editor ?: return
        stack.remove(Screen.EDITOR)
        editor = null
        store.setOpen(e.note.id, false)
        if (e.isNew && e.note.title.isBlank() && e.content.isEmpty && !e.note.isLocked) store.drop(e.note.id)
        flush()
    }

    fun delete(id: String) {
        store.get(id)?.lock?.let { fingerprints.forget(it.keyId) }
        if (editor?.note?.id == id) {
            stack.remove(Screen.EDITOR)
            editor = null
            store.setOpen(id, false)
        }
        store.delete(id)
        flush()
    }

    private fun flush() { app.scope.launch { store.flush() } }

    // --- Verrouillage ---

    fun cancelUnlock() { unlock = null }

    fun unlockWithCode(code: String) {
        val request = unlock ?: return
        val lock = request.note.lock ?: return
        val wait = blockedUntil - SystemClock.elapsedRealtime()
        if (wait > 0) {
            unlock = request.copy(error = "Trop d'essais. Réessayez dans ${wait / 1000 + 1} s.")
            return
        }
        unlock = request.copy(busy = true, error = null)
        viewModelScope.launch {
            val key = withContext(Dispatchers.Default) {
                keyring.find(lock.secretId)?.let { NoteCrypto.unlock(lock, code, it) }
            }
            if (unlock?.note?.id != request.note.id) return@launch
            if (key == null) {
                if (++failures % MAX_FAILURES == 0) blockedUntil = SystemClock.elapsedRealtime() + BLOCK_MS
                unlock = request.copy(error = "Code incorrect.", busy = false)
            } else {
                failures = 0
                openUnlocked(request, key)
            }
        }
    }

    fun startFingerprint(): Cipher? {
        val cipher = fingerprints.startUnlock()
        if (cipher == null) {
            unlock = unlock?.copy(
                fingerprint = false,
                error = "Les empreintes du téléphone ont changé. Entrez le code.",
            )
        }
        return cipher
    }

    fun finishFingerprint(approved: Cipher?) {
        val request = unlock ?: return
        val key = approved?.let { fingerprints.finishUnlock(it, request.note.lock!!.keyId) }
        if (key == null) unlock = request.copy(error = "Empreinte inutilisable. Entrez le code.")
        else openUnlocked(request, key)
    }

    private fun openUnlocked(request: UnlockRequest, key: ByteArray) {
        unlock = null
        // La synchronisation a pu apporter une version plus récente entre-temps.
        val note = store.get(request.note.id)?.takeIf { !it.deleted } ?: return
        val content = when {
            note.lock?.keyId != request.note.lock?.keyId -> null
            else -> note.sealed?.let { runCatching { NoteCrypto.open(it, key) }.getOrNull() }
        }
        if (content == null) {
            say("Cette note vient de changer ou est abîmée. Réessayez.")
            return
        }
        // Première fois : la création de la clé peut prendre une seconde.
        app.scope.launch { fingerprints.enroll(note.lock!!.keyId, key) }
        openEditor(NoteEditor(store, note, content, key, isNew = false))
    }

    /** Verrouille la note ouverte, ou change son code. */
    fun setCode(code: String) {
        val e = editor ?: return
        viewModelScope.launch {
            val key = e.key ?: NoteCrypto.newKey()
            val info = withContext(Dispatchers.Default) {
                runCatching {
                    NoteCrypto.lock(key, code, keyring.active(), e.note.lock?.keyId ?: newId())
                        .also { fingerprints.enroll(it.keyId, key) }
                }.getOrNull()
            }
            if (info == null) {
                say("Verrouillage impossible sur ce téléphone.")
                return@launch
            }
            if (editor !== e) return@launch
            e.lock(info, key)
            flush()
            say("Note verrouillée.")
            if (!settings.settings.value.securityKeyShown) showSecurityKey()
        }
    }

    fun removeLock() {
        val e = editor ?: return
        e.note.lock?.let { fingerprints.forget(it.keyId) }
        e.unlock()
        say("Verrou retiré.")
    }

    fun showSecurityKey() {
        securityKey = runCatching { keyring.active().toText() }
            .onFailure { say("Clé de sécurité indisponible sur ce téléphone.") }.getOrNull()
    }

    fun securityKeySeen() {
        securityKey = null
        settings.update { it.copy(securityKeyShown = true) }
    }

    fun importSecurityKey(text: String): Boolean {
        val secret = SecuritySecret.parse(text) ?: return false
        if (runCatching { keyring.import(secret) }.isFailure) return false
        settings.update { it.copy(securityKeyShown = true) }
        unlock?.let { u -> unlock = u.copy(missingSecret = keyring.find(u.note.lock!!.secretId) == null, error = null) }
        say("Clé de sécurité ajoutée.")
        return true
    }

    fun onBackground() {
        leftAt = SystemClock.elapsedRealtime()
        flush()
    }

    fun onForeground() {
        val away = leftAt?.let { SystemClock.elapsedRealtime() - it } ?: 0
        leftAt = null
        if (away > RELOCK_MS && editor?.key != null) {
            // Vide aussi les écrans ouverts par-dessus.
            while (screen != Screen.EDITOR && stack.size > 1) stack.removeAt(stack.lastIndex)
            closeEditor()
        }
    }

    // --- Synchronisation ---

    fun sync(automatic: Boolean = false) {
        if (syncing) return
        val account = settings.settings.value.nas
        if (account == null) {
            go(Screen.NAS)
            say("Indiquez d'abord votre NAS.")
            return
        }
        val config = settings.nasConfig()
        if (config == null) {
            go(Screen.NAS)
            say("Saisissez de nouveau le mot de passe du NAS.")
            return
        }
        runSync(config, automatic)
    }

    /** Enregistre le compte après une première synchronisation réussie. */
    fun connect(config: WebDavConfig) {
        if (!syncing) runSync(config, automatic = false, saveAccount = true)
    }

    fun disconnect() {
        settings.update { it.copy(nas = null, lastSync = null) }
        say("NAS déconnecté. Les notes restent sur le téléphone et sur le NAS.")
    }

    fun trustCertificate() {
        val prompt = certificate ?: return
        certificate = null
        connect(prompt.config.copy(trustedCert = prompt.fingerprint))
    }

    fun refuseCertificate() { certificate = null }

    private fun runSync(config: WebDavConfig, automatic: Boolean, saveAccount: Boolean = false) {
        syncing = true
        viewModelScope.launch {
            try {
                val stateName = Integer.toHexString("${config.url}|${config.user}|${config.folder}".hashCode())
                val result = SyncEngine(store, WebDavClient(config), File(app.filesDir, "sync/$stateName.json")).sync()
                if (saveAccount) {
                    settings.saveNas(config)
                    if (screen == Screen.NAS) back()
                }
                settings.update { it.copy(lastSync = System.currentTimeMillis()) }
                if (!automatic || result.conflicts > 0 || result.unreadable > 0) say(describe(result))
            } catch (e: UntrustedCertificateException) {
                certificate = CertificatePrompt(config, e.fingerprint, changed = config.trustedCert != null)
            } catch (e: SyncException) {
                say(e.message!!)
            } catch (e: Exception) {
                say("La synchronisation a échoué. Vos notes restent sur le téléphone.")
            } finally {
                syncing = false
            }
        }
    }

    private fun describe(r: SyncResult): String = when {
        r.conflicts > 0 -> "Synchronisé. ${r.conflicts} note(s) modifiée(s) des deux côtés : les deux versions sont gardées."
        r.unreadable > 0 -> "Synchronisé, sauf ${r.unreadable} fichier(s) illisible(s) sur le NAS."
        r.sent + r.received == 0 -> "Tout est déjà à jour."
        else -> "Synchronisé : ${r.sent} envoyée(s), ${r.received} reçue(s)."
    }

    private companion object {
        const val MAX_FAILURES = 5
        const val BLOCK_MS = 30_000L
        const val RELOCK_MS = 60_000L
    }
}
