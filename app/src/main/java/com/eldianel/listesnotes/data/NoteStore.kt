package com.eldianel.listesnotes.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Écrit dans un fichier temporaire puis renomme : une coupure ne laisse jamais un fichier à moitié écrit. */
fun File.writeAtomically(text: String) {
    parentFile?.mkdirs()
    val tmp = File(parentFile, "$name.tmp")
    tmp.outputStream().use { it.write(text.toByteArray()); it.fd.sync() }
    if (!tmp.renameTo(this)) throw IOException("Impossible d'écrire $name")
}

/**
 * Toutes les notes, en mémoire et sur disque (un fichier par note).
 * Une modification est visible immédiatement et enregistrée dans la foulée.
 */
class NoteStore(
    private val dir: File,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val writeDelayMs: Long = 250,
) {
    private val lock = Any()
    private val _notes = MutableStateFlow<Map<String, Note>>(emptyMap())
    val notes: StateFlow<Map<String, Note>> = _notes.asStateFlow()

    private val _writeFailed = MutableStateFlow(false)
    val writeFailed: StateFlow<Boolean> = _writeFailed.asStateFlow()

    private val dirty = mutableSetOf<String>()
    private val openIds = mutableSetOf<String>()
    private val writeMutex = Mutex()

    suspend fun load() = withContext(io) {
        dir.mkdirs()
        val loaded = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
            val note = runCatching { parseNote(f.readText()) }.getOrNull()?.takeIf { "${it.id}.json" == f.name }
            // Fichier abîmé : on le garde de côté, sans bloquer les autres notes.
            if (note == null) f.renameTo(File(dir, "${f.name}.abime"))
            note
        }.associateBy { it.id }
        synchronized(lock) { _notes.value = loaded + _notes.value }
    }

    fun get(id: String): Note? = _notes.value[id]

    fun put(note: Note) {
        synchronized(lock) {
            _notes.value = _notes.value + (note.id to note)
            dirty += note.id
        }
        scheduleWrite()
    }

    fun delete(id: String) {
        get(id)?.let { put(it.tombstone()) }
    }

    /** Oublie complètement une note jamais synchronisée. */
    fun drop(id: String) {
        synchronized(lock) {
            _notes.value = _notes.value - id
            dirty += id
        }
        scheduleWrite()
    }

    /** Une note ouverte n'est jamais remplacée par la synchronisation. */
    fun setOpen(id: String, open: Boolean) {
        synchronized(lock) { if (open) openIds += id else openIds -= id }
    }

    fun isOpen(id: String) = synchronized(lock) { id in openIds }

    /** Remplace la version locale seulement si elle n'a pas bougé depuis [expectedRev]. */
    fun applyRemote(note: Note, expectedRev: String?): Boolean {
        synchronized(lock) {
            if (note.id in openIds || _notes.value[note.id]?.rev != expectedRev) return false
            _notes.value = _notes.value + (note.id to note)
            dirty += note.id
        }
        scheduleWrite()
        return true
    }

    private fun scheduleWrite() {
        scope.launch { delay(writeDelayMs); flush() }
    }

    suspend fun flush() = writeMutex.withLock {
        withContext(io) {
            val ids = synchronized(lock) { dirty.toList().also { dirty.clear() } }
            var failed = false
            for (id in ids) {
                val note = get(id)
                val file = File(dir, "$id.json")
                try {
                    if (note == null) file.delete() else file.writeAtomically(note.toJson())
                } catch (_: IOException) {
                    failed = true
                    synchronized(lock) { dirty += id }
                }
            }
            if (ids.isNotEmpty()) _writeFailed.value = failed
        }
    }
}
