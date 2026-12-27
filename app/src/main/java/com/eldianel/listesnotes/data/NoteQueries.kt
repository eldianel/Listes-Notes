package com.eldianel.listesnotes.data

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

enum class SortMode(val label: String) {
    ALPHABETICAL("Alphabétique"),
    COLOR("Par couleur"),
    MEMOS_FIRST("Mémos d'abord"),
    LISTS_FIRST("Listes d'abord"),
}

enum class ViewMode(val label: String) {
    SHORT("Liste courte"),
    DETAIL("Détail"),
    SMALL_GRID("Petits blocs"),
    LARGE_GRID("Gros blocs"),
}

const val SHORT_TITLE_LENGTH = 28

val Note.displayTitle: String get() = title.trim().ifEmpty { "Sans titre" }

val Note.shortTitle: String get() {
    val t = displayTitle
    if (t.length <= SHORT_TITLE_LENGTH) return t
    // Ne pas couper un émoji en deux.
    val cut = if (t[SHORT_TITLE_LENGTH - 1].isHighSurrogate()) SHORT_TITLE_LENGTH - 1 else SHORT_TITLE_LENGTH
    return t.take(cut)
}

fun sortNotes(notes: List<Note>, mode: SortMode): List<Note> {
    val collator = Collator.getInstance(Locale.FRENCH).apply { strength = Collator.SECONDARY }
    val byTitle = Comparator<Note> { a, b -> collator.compare(a.displayTitle, b.displayTitle) }.thenBy { it.id }
    return notes.sortedWith(
        when (mode) {
            SortMode.ALPHABETICAL -> byTitle
            SortMode.COLOR -> compareBy<Note> { it.color }.then(byTitle)
            SortMode.MEMOS_FIRST -> compareBy<Note> { it.type != NoteType.MEMO }.then(byTitle)
            SortMode.LISTS_FIRST -> compareBy<Note> { it.type != NoteType.LIST }.then(byTitle)
        }
    )
}

private val accents = Regex("\\p{Mn}+")
private fun fold(s: String) =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(accents, "").lowercase(Locale.FRENCH)

/** Cherche tous les mots, sans tenir compte des accents ni des majuscules. */
fun searchNotes(notes: List<Note>, query: String): List<Note> {
    val words = fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return notes
    return notes.filter { n ->
        val haystack = fold(buildString {
            append(n.title).append('\n')
            n.content?.let { c ->
                append(c.text)
                c.items.forEach { append('\n').append(it.text) }
            }
        })
        words.all { it in haystack }
    }
}
