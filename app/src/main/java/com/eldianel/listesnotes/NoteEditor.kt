package com.eldianel.listesnotes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.eldianel.listesnotes.data.ListItem
import com.eldianel.listesnotes.data.LockInfo
import com.eldianel.listesnotes.data.Note
import com.eldianel.listesnotes.data.NoteContent
import com.eldianel.listesnotes.data.NoteStore
import com.eldianel.listesnotes.data.touched
import com.eldianel.listesnotes.security.NoteCrypto

/** Note ouverte. Chaque changement est transmis aussitôt au [store], chiffré si la note est verrouillée. */
class NoteEditor(
    private val store: NoteStore,
    note: Note,
    content: NoteContent,
    key: ByteArray?,
    val isNew: Boolean,
) {
    var note by mutableStateOf(note)
        private set
    var content by mutableStateOf(content)
        private set
    var key: ByteArray? = key
        private set

    fun setTitle(title: String) = save(note.copy(title = title.replace('\n', ' ')))
    fun setColor(index: Int) = save(note.copy(color = index))

    fun replaceContent(next: NoteContent) {
        if (next == content) return
        content = next
        save(note)
    }

    fun addItem(text: String) = insertItem(content.items.size, text)

    fun insertItem(index: Int, text: String) {
        if (text.isBlank()) return
        val items = content.items.toMutableList()
        items.add(index.coerceIn(0, items.size), ListItem(text = text.trim()))
        replaceContent(content.copy(items = items))
    }

    fun insertAfter(id: String, text: String) = insertItem(content.items.indexOfFirst { it.id == id } + 1, text)

    fun editItem(id: String, text: String) {
        if (text.isNotBlank()) mapItem(id) { it.copy(text = text.trim()) }
    }

    fun toggleItem(id: String) = mapItem(id) { it.copy(done = !it.done) }
    fun removeItem(id: String) = replaceContent(content.copy(items = content.items.filter { it.id != id }))

    fun moveItem(from: Int, to: Int) {
        if (from !in content.items.indices || to !in content.items.indices) return
        replaceContent(content.copy(items = content.items.toMutableList().apply { add(to, removeAt(from)) }))
    }

    fun lock(info: LockInfo, noteKey: ByteArray) {
        key = noteKey
        save(note.copy(lock = info))
    }

    fun unlock() {
        key = null
        save(note.copy(lock = null))
    }

    private fun mapItem(id: String, change: (ListItem) -> ListItem) =
        replaceContent(content.copy(items = content.items.map { if (it.id == id) change(it) else it }))

    private fun save(next: Note) {
        val k = key
        note = next.copy(
            content = if (k == null) content else null,
            sealed = k?.let { NoteCrypto.seal(content, it) },
        ).touched()
        store.put(note)
    }
}
