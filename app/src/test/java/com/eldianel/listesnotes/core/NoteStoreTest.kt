package com.eldianel.listesnotes.core

import com.eldianel.listesnotes.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoteStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun store() = NoteStore(tmp.root, CoroutineScope(Dispatchers.Default), writeDelayMs = 0)
    private fun memo(text: String) = Note(type = NoteType.MEMO, createdAt = 1, modifiedAt = 1, content = NoteContent(text))

    @Test fun `notes survive a restart`() = runBlocking {
        val note = memo("bonjour")
        store().apply { put(note); flush() }
        assertEquals(note, store().apply { load() }.get(note.id))
    }
    @Test fun `damaged file is set aside and others load`() = runBlocking {
        val note = memo("ok"); store().apply { put(note); flush() }
        tmp.root.resolve("cassé.json").writeText("{\"id\":")
        val s = store().apply { load() }
        assertEquals(setOf(note.id), s.notes.value.keys)
        assertTrue(tmp.root.resolve("cassé.json.abime").exists())
    }
    @Test fun `deletion keeps a marker without content`() = runBlocking {
        val note = memo("privé"); val s = store(); s.put(note); s.delete(note.id); s.flush()
        assertTrue(s.get(note.id)!!.deleted)
        assertFalse("privé" in tmp.root.resolve("${note.id}.json").readText())
    }
    @Test fun `remote version never replaces an open or changed note`() {
        val s = store(); val note = memo("a"); s.put(note)
        val theirs = note.copy(content = NoteContent("b")).touched()
        assertFalse(s.applyRemote(theirs, "autre"))
        s.setOpen(note.id, true); assertFalse(s.applyRemote(theirs, note.rev))
        s.setOpen(note.id, false); assertTrue(s.applyRemote(theirs, note.rev))
    }
}
