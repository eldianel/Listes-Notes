package com.eldianel.listesnotes.sync

import com.eldianel.listesnotes.data.Note
import com.eldianel.listesnotes.data.NoteJson
import com.eldianel.listesnotes.data.NoteStore
import com.eldianel.listesnotes.data.displayTitle
import com.eldianel.listesnotes.data.newId
import com.eldianel.listesnotes.data.parseNote
import com.eldianel.listesnotes.data.toJson
import com.eldianel.listesnotes.data.touched
import com.eldianel.listesnotes.data.writeAtomically
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

class RemoteFile(val text: String, val etag: String?)

/** Le fichier distant a changé entre la lecture et l'écriture. */
class RemoteChangedException : Exception()

/** Dossier distant contenant un fichier `<id>.json` par note. */
interface RemoteStore {
    /** Identifiant de chaque note → empreinte de version du serveur, si elle est connue. */
    suspend fun list(): Map<String, String?>
    suspend fun get(id: String): RemoteFile
    /** [expectedEtag] : version attendue ; [create] : le fichier ne doit pas exister. */
    suspend fun put(id: String, text: String, expectedEtag: String?, create: Boolean): String?
}

@Serializable
data class SyncBase(val rev: String, val etag: String? = null)

data class SyncResult(val sent: Int = 0, val received: Int = 0, val conflicts: Int = 0, val unreadable: Int = 0)

/** Compare chaque note à la dernière version synchronisée pour savoir de quel côté elle a changé. */
class SyncEngine(
    private val store: NoteStore,
    private val remote: RemoteStore,
    private val stateFile: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val stateSerializer = MapSerializer(String.serializer(), SyncBase.serializer())
    private lateinit var bases: MutableMap<String, SyncBase>
    private var result = SyncResult()

    suspend fun sync(): SyncResult = withContext(io) {
        result = SyncResult()
        bases = runCatching { NoteJson.decodeFromString(stateSerializer, stateFile.readText()) }
            .getOrDefault(emptyMap()).toMutableMap()
        try {
            val listing = remote.list()
            for (id in store.notes.value.keys + listing.keys) {
                if (store.isOpen(id)) continue
                try {
                    syncOne(id, id in listing, listing[id])
                } catch (_: RemoteChangedException) {
                    // Un autre appareil vient d'écrire : on verra à la prochaine synchronisation.
                }
            }
        } finally {
            store.flush()
            stateFile.writeAtomically(NoteJson.encodeToString(stateSerializer, bases))
        }
        result
    }

    private suspend fun syncOne(id: String, onServer: Boolean, tag: String?) {
        val local = store.get(id)
        val base = bases[id]
        if (!onServer) {
            when {
                local == null -> bases -= id
                local.deleted && base == null -> store.drop(id)
                else -> upload(local, null, create = true)
            }
            return
        }
        val localChanged = local != null && local.rev != base?.rev
        if (local != null && base?.etag != null && base.etag == tag) {
            if (localChanged) upload(local, tag)
            return
        }

        val file = remote.get(id)
        val theirs = runCatching { parseNote(file.text) }.getOrNull()?.takeIf { it.id == id }
        if (theirs == null) {
            // Envoi interrompu ou fichier abîmé : la copie du téléphone le répare.
            if (local != null) upload(local, file.etag) else result = result.copy(unreadable = result.unreadable + 1)
            return
        }
        val remoteChanged = theirs.rev != base?.rev
        when {
            local == null -> receive(theirs, null, file.etag)
            theirs.rev == local.rev -> bases[id] = SyncBase(local.rev, file.etag)
            !localChanged -> receive(theirs, local.rev, file.etag)
            !remoteChanged -> upload(local, file.etag)
            local.deleted -> receive(theirs, local.rev, file.etag)
            theirs.deleted -> upload(local, file.etag)
            else -> {
                val copy = local.copy(id = newId(), title = "${local.displayTitle} (copie en conflit)").touched(local.modifiedAt)
                if (receive(theirs, local.rev, file.etag)) {
                    store.put(copy)
                    result = result.copy(conflicts = result.conflicts + 1)
                    upload(copy, null, create = true)
                }
            }
        }
    }

    private suspend fun upload(note: Note, etag: String?, create: Boolean = false) {
        val newTag = remote.put(note.id, note.toJson(), etag, create)
        bases[note.id] = SyncBase(note.rev, newTag)
        result = result.copy(sent = result.sent + 1)
    }

    private fun receive(note: Note, expectedRev: String?, etag: String?): Boolean {
        if (!store.applyRemote(note, expectedRev)) return false
        bases[note.id] = SyncBase(note.rev, etag)
        result = result.copy(received = result.received + 1)
        return true
    }
}
