package com.eldianel.listesnotes.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class NoteType { MEMO, LIST }

@Serializable
enum class TextStyleKind { BOLD, ITALIC, UNDERLINE, STRIKE, COLOR }

/** Mise en forme de [start] (inclus) à [end] (exclu). [color] (ARGB) ne sert qu'à [TextStyleKind.COLOR]. */
@Serializable
data class TextSpan(val start: Int, val end: Int, val kind: TextStyleKind, val color: Int? = null)

@Serializable
data class ListItem(val id: String = newId(), val text: String, val done: Boolean = false)

/** Ce qui est chiffré lorsque la note est verrouillée. */
@Serializable
data class NoteContent(
    val text: String = "",
    val spans: List<TextSpan> = emptyList(),
    val items: List<ListItem> = emptyList(),
) {
    val isEmpty get() = text.isBlank() && items.isEmpty()
}

@Serializable
data class Sealed(val iv: String, val data: String)

/** Clé de la note, elle-même chiffrée par le code et la clé de sécurité du téléphone. */
@Serializable
data class LockInfo(
    val keyId: String,
    val secretId: String,
    val salt: String,
    val iterations: Int,
    val wrappedKey: Sealed,
)

@Serializable
data class Note(
    val id: String = newId(),
    val type: NoteType,
    val title: String = "",
    val color: Int = 0,
    val createdAt: Long,
    val modifiedAt: Long,
    /** Change à chaque modification ; sert à la synchronisation. */
    val rev: String = newId(),
    val deleted: Boolean = false,
    /** Contenu en clair, absent si la note est verrouillée. */
    val content: NoteContent? = null,
    val sealed: Sealed? = null,
    val lock: LockInfo? = null,
) {
    val isLocked get() = lock != null
}

fun newId(): String = UUID.randomUUID().toString()

fun Note.touched(now: Long = System.currentTimeMillis()) = copy(rev = newId(), modifiedAt = now)

/** Marqueur de suppression : plus aucun contenu, mais transmis aux autres appareils. */
fun Note.tombstone(now: Long = System.currentTimeMillis()) =
    copy(title = "", content = null, sealed = null, lock = null, deleted = true).touched(now)

val NoteJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

fun Note.toJson(): String = NoteJson.encodeToString(Note.serializer(), this)
fun parseNote(json: String): Note = NoteJson.decodeFromString(Note.serializer(), json)
