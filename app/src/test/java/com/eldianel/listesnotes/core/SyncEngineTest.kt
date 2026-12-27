package com.eldianel.listesnotes.core

import com.eldianel.listesnotes.data.*
import com.eldianel.listesnotes.sync.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class FakeNas : RemoteStore {
    val files = mutableMapOf<String, Pair<String, Int>>()
    var beforePut: () -> Unit = {}
    private var n = 0
    override suspend fun list() = files.mapValues { "\"${it.value.second}\"" }
    override suspend fun get(id: String) = files.getValue(id).let { RemoteFile(it.first, "\"${it.second}\"") }
    override suspend fun put(id: String, text: String, expectedEtag: String?, create: Boolean): String? {
        beforePut()
        val current = files[id]?.let { "\"${it.second}\"" }
        if (create && current != null || expectedEtag != null && expectedEtag != current) throw RemoteChangedException()
        files[id] = text to ++n
        return null // comme beaucoup de serveurs WebDAV
    }
}

class SyncEngineTest {
    @get:Rule val tmp = TemporaryFolder()
    private val nas = FakeNas()
    private inner class Phone(name: String) {
        val store = NoteStore(tmp.root.resolve(name), CoroutineScope(Dispatchers.Default), writeDelayMs = 0)
        private val engine = SyncEngine(store, nas, tmp.root.resolve("$name-state.json"))
        fun sync() = runBlocking { engine.sync() }
        fun edit(id: String, text: String) = store.put(store.get(id)!!.copy(content = NoteContent(text)).touched())
        fun text(id: String) = store.get(id)?.content?.text
        val visible get() = store.notes.value.values.filter { !it.deleted }
    }
    private val a by lazy { Phone("a") }; private val b by lazy { Phone("b") }
    private val note = Note(type = NoteType.MEMO, title = "T", createdAt = 1, modifiedAt = 1, content = NoteContent("v1"))
    private fun shared() { a.store.put(note); a.sync(); b.sync() }

    @Test fun `edits travel both ways then settle`() {
        shared(); assertEquals("v1", b.text(note.id))
        b.edit(note.id, "v2"); b.sync(); a.sync(); assertEquals("v2", a.text(note.id))
        repeat(2) { assertEquals(SyncResult(), a.sync()); assertEquals(SyncResult(), b.sync()) }
    }
    @Test fun `edits on both sides keep both versions everywhere`() {
        shared(); a.edit(note.id, "de A"); b.edit(note.id, "de B")
        a.sync(); assertEquals(1, b.sync().conflicts); a.sync()
        for (p in listOf(a, b)) assertEquals(setOf("de A", "de B"), p.visible.map { it.content!!.text }.toSet())
        assertEquals(0, a.sync().conflicts + b.sync().conflicts)
    }
    @Test fun `deletion travels`() {
        shared(); a.store.delete(note.id); a.sync(); b.sync()
        assertTrue(b.visible.isEmpty()); assertFalse("v1" in nas.files.getValue(note.id).first)
    }
    @Test fun `edit wins over deletion, whichever syncs first`() {
        shared(); a.store.delete(note.id); b.edit(note.id, "gardé"); a.sync(); b.sync(); a.sync()
        assertEquals("gardé", a.text(note.id)); assertEquals("gardé", b.text(note.id))
        b.edit(note.id, "encore"); a.store.delete(note.id); b.sync(); a.sync()
        assertEquals("encore", a.text(note.id))
    }
    @Test fun `truncated file on the NAS is repaired`() {
        shared(); nas.files[note.id] = "{\"id\":\"" to 999
        a.sync(); b.sync(); assertEquals("v1", parseNote(nas.files.getValue(note.id).first).content!!.text)
    }
    @Test fun `file removed by hand on the NAS is sent again`() {
        shared(); nas.files.clear(); a.sync(); assertTrue(note.id in nas.files)
    }
    @Test fun `unreadable file unknown to the phone is reported, not touched`() {
        val id = newId(); nas.files[id] = "???" to 1
        assertEquals(1, a.sync().unreadable); assertEquals("???", nas.files.getValue(id).first)
    }
    @Test fun `edit made during upload is sent next time`() {
        a.store.put(note); nas.beforePut = { nas.beforePut = {}; a.edit(note.id, "pendant") }
        a.sync(); assertEquals("pendant", a.text(note.id)); a.sync(); b.sync()
        assertEquals("pendant", b.text(note.id))
    }
    @Test fun `open note is left alone`() {
        shared(); b.edit(note.id, "v2"); b.sync()
        a.store.setOpen(note.id, true); a.sync(); assertEquals("v1", a.text(note.id))
        a.store.setOpen(note.id, false); a.sync(); assertEquals("v2", a.text(note.id))
    }
    @Test fun `reinstalled phone gets everything back`() { shared(); assertEquals(1, Phone("neuf").apply { sync() }.visible.size) }
}
