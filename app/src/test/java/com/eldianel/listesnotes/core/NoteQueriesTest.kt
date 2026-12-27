package com.eldianel.listesnotes.core

import com.eldianel.listesnotes.data.*
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteQueriesTest {
    private fun note(title: String, type: NoteType = NoteType.MEMO, color: Int = 0, text: String = "", items: List<String> = emptyList(), locked: Boolean = false) =
        Note(type = type, title = title, color = color, createdAt = 0, modifiedAt = 0,
            content = if (locked) null else NoteContent(text, items = items.map { ListItem(text = it) }))

    private val notes = listOf(note("Zèbre", color = 1), note("école", NoteType.LIST, 2, items = listOf("Pâtes")), note("Eau", color = 0, text = "Forêt noire"), note("abricot", NoteType.LIST, 1))
    private fun titles(m: SortMode) = sortNotes(notes, m).map { it.title }

    @Test fun `alphabetical ignores case and accents`() = assertEquals(listOf("abricot", "Eau", "école", "Zèbre"), titles(SortMode.ALPHABETICAL))
    @Test fun `by color then title`() = assertEquals(listOf("Eau", "abricot", "Zèbre", "école"), titles(SortMode.COLOR))
    @Test fun `memos first`() = assertEquals(listOf("Eau", "Zèbre", "abricot", "école"), titles(SortMode.MEMOS_FIRST))
    @Test fun `lists first`() = assertEquals(listOf("abricot", "école", "Eau", "Zèbre"), titles(SortMode.LISTS_FIRST))
    @Test fun `search ignores accents and covers items`() {
        assertEquals(listOf("école"), searchNotes(notes, "pates").map { it.title })
        assertEquals(listOf("Eau"), searchNotes(notes, "NOIRE foret").map { it.title })
        assertEquals(4, searchNotes(notes, "  ").size)
    }
    @Test fun `locked note is found by title only`() = assertEquals(1, searchNotes(listOf(note("Banque", locked = true)), "banq").size)
    @Test fun `short title is 28 characters`() {
        assertEquals("1234567890123456789012345678", note("1234567890123456789012345678901").shortTitle)
        assertEquals("Sans titre", note("  ").shortTitle)
    }
}
