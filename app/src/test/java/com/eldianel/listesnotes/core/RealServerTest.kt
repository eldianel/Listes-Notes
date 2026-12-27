package com.eldianel.listesnotes.core

import com.eldianel.listesnotes.data.*
import com.eldianel.listesnotes.sync.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Facultatif, contre un vrai serveur : -Dwebdav.url=… -Dwebdav.user=… -Dwebdav.password=… */
class RealServerTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `two phones share notes through a real server`() = runBlocking {
        val url = System.getProperty("webdav.url")
        assumeTrue(url != null)
        val config = WebDavConfig(url!!, System.getProperty("webdav.user"), System.getProperty("webdav.password"), "home/Listes été ${newId().take(8)}")
        class Phone(val name: String) {
            val store = NoteStore(tmp.root.resolve(name), CoroutineScope(Dispatchers.Default), writeDelayMs = 0)
            suspend fun sync() = SyncEngine(store, WebDavClient(config), tmp.root.resolve("$name.state")).sync()
            fun edit(id: String, text: String) = store.put(store.get(id)!!.copy(content = NoteContent(text)).touched())
            fun texts() = store.notes.value.values.filter { !it.deleted }.map { it.content!!.text }.toSet()
        }
        val a = Phone("a"); val b = Phone("b")
        val note = Note(type = NoteType.MEMO, title = "Été", createdAt = 1, modifiedAt = 1, content = NoteContent("œufs"))
        a.store.put(note)
        assertEquals(1, a.sync().sent); assertEquals(1, b.sync().received); assertEquals(setOf("œufs"), b.texts())
        b.edit(note.id, "v2"); assertEquals(1, b.sync().sent); assertEquals(1, a.sync().received)
        a.edit(note.id, "de A"); b.edit(note.id, "de B")
        a.sync(); assertEquals(1, b.sync().conflicts); a.sync()
        assertEquals(setOf("de A", "de B"), a.texts()); assertEquals(a.texts(), b.texts())
        assertEquals(SyncResult(), b.sync())
        a.store.delete(note.id); a.sync(); b.sync(); assertEquals(1, b.texts().size)
        val wrong = runCatching { WebDavClient(config.copy(password = "non")).list() }.exceptionOrNull()
        assertTrue("mot de passe" in wrong!!.message!!)
    }
}
