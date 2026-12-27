package com.eldianel.listesnotes.core

import com.eldianel.listesnotes.data.*
import com.eldianel.listesnotes.security.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoteCryptoTest {
    @get:Rule val tmp = TemporaryFolder()
    private val secret = SecuritySecret.random()
    private val key = NoteCrypto.newKey()

    @Test fun `right code opens, wrong code or other phone does not`() {
        val lock = NoteCrypto.lock(key, "1234", secret)
        assertArrayEquals(key, NoteCrypto.unlock(lock, "1234", secret))
        assertNull(NoteCrypto.unlock(lock, "1235", secret))
        assertNull(NoteCrypto.unlock(lock, "1234", SecuritySecret.random()))
    }
    @Test fun `changing the code keeps the content readable`() {
        val content = NoteContent("très secret")
        val sealed = NoteCrypto.seal(content, key)
        val first = NoteCrypto.lock(key, "1234", secret)
        val second = NoteCrypto.lock(key, "99999", secret, first.keyId)
        assertNull(NoteCrypto.unlock(second, "1234", secret))
        assertEquals(content, NoteCrypto.open(sealed, NoteCrypto.unlock(second, "99999", secret)!!))
    }
    @Test fun `file of a locked note contains neither content nor secret`() {
        val note = Note(type = NoteType.MEMO, title = "Banque", createdAt = 0, modifiedAt = 0,
            sealed = NoteCrypto.seal(NoteContent("IBAN FR76"), key), lock = NoteCrypto.lock(key, "4821", secret))
        val json = note.toJson()
        for (hidden in listOf("IBAN", "4821", NoteCrypto.b64(secret.bytes), NoteCrypto.b64(key))) assertFalse(hidden in json)
        assertEquals(note, parseNote(json))
    }
    @Test fun `security key survives being written down`() {
        repeat(200) {
            val s = SecuritySecret.random()
            assertArrayEquals(s.bytes, SecuritySecret.parse(" " + s.toText().lowercase().replace('0', 'o').replace("-", " "))!!.bytes)
        }
        assertEquals(34, secret.toText().length)
        val t = secret.toText()
        assertNull(SecuritySecret.parse((if (t[0] == 'A') "B" else "A") + t.drop(1)))
        assertNull(SecuritySecret.parse("")); assertNull(SecuritySecret.parse("éé"))
    }
    @Test fun `keyring keeps the old key after importing another`() {
        val box = object : SecretBox { override fun encrypt(plain: String) = plain.reversed(); override fun decrypt(cipherText: String) = cipherText.reversed() }
        val file = tmp.root.resolve("k/keys")
        val mine = Keyring(file, box).active()
        Keyring(file, box).import(secret)
        val again = Keyring(file, box)
        assertEquals(secret.id, again.active().id)
        assertNotNull(again.find(mine.id))
    }
}
