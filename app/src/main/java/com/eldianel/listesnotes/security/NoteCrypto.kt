package com.eldianel.listesnotes.security

import com.eldianel.listesnotes.data.LockInfo
import com.eldianel.listesnotes.data.NoteContent
import com.eldianel.listesnotes.data.NoteJson
import com.eldianel.listesnotes.data.Sealed
import com.eldianel.listesnotes.data.newId
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Clé de sécurité du téléphone : 128 bits aléatoires, jamais envoyés au NAS.
 * Sans elle, on ne peut pas essayer les codes sur une copie des fichiers.
 */
class SecuritySecret(val bytes: ByteArray) {
    init { require(bytes.size == SIZE) }

    /** Identifiant non secret, pour savoir quelle clé ouvre quelle note. */
    val id: String = MessageDigest.getInstance("SHA-256")
        .digest("listes-notes-id".toByteArray() + bytes).take(6).joinToString("") { "%02x".format(it) }

    /** 26 caractères par groupes de 4, sans lettres ambiguës, suivis de 2 caractères de contrôle. */
    fun toText(): String = (encode(bytes) + checksum(bytes)).chunked(4).joinToString("-")

    companion object {
        const val SIZE = 16
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

        fun random() = SecuritySecret(ByteArray(SIZE).also { SecureRandom().nextBytes(it) })

        fun parse(text: String): SecuritySecret? {
            val t = text.uppercase().replace('O', '0').replace('I', '1').replace('L', '1')
                .filter { it.isLetterOrDigit() }
            if (t.length != 28 || t.any { it !in ALPHABET }) return null
            var acc = 0
            var bits = 0
            val out = ArrayList<Byte>()
            for (c in t.take(26)) {
                acc = (acc shl 5) or ALPHABET.indexOf(c)
                bits += 5
                if (bits >= 8) {
                    bits -= 8
                    out += (acc shr bits).toByte()
                    acc = acc and ((1 shl bits) - 1)
                }
            }
            val bytes = out.toByteArray()
            return if (bytes.size == SIZE && checksum(bytes) == t.takeLast(2)) SecuritySecret(bytes) else null
        }

        private fun encode(data: ByteArray): String = buildString {
            var acc = 0
            var bits = 0
            for (b in data) {
                acc = (acc shl 8) or (b.toInt() and 0xff)
                bits += 8
                while (bits >= 5) {
                    bits -= 5
                    append(ALPHABET[(acc shr bits) and 31])
                }
                acc = acc and ((1 shl bits) - 1)
            }
            if (bits > 0) append(ALPHABET[(acc shl (5 - bits)) and 31])
        }

        private fun checksum(data: ByteArray): String {
            val h = MessageDigest.getInstance("SHA-256").digest(data)
            return "${ALPHABET[h[0].toInt() and 31]}${ALPHABET[h[1].toInt() and 31]}"
        }
    }
}

object NoteCrypto {
    const val MIN_CODE = 4
    const val MAX_CODE = 12
    private const val ITERATIONS = 200_000
    private val random = SecureRandom()

    fun newKey(): ByteArray = ByteArray(32).also { random.nextBytes(it) }

    /** Protège [key] par le code. [keyId] est conservé quand on change seulement le code. */
    fun lock(key: ByteArray, code: String, secret: SecuritySecret, keyId: String = newId()): LockInfo {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val kek = derive(code, salt, ITERATIONS, secret)
        return LockInfo(keyId, secret.id, b64(salt), ITERATIONS, encrypt(kek, key, keyId))
    }

    /** La clé de la note, ou `null` si le code est faux. */
    fun unlock(info: LockInfo, code: String, secret: SecuritySecret): ByteArray? = try {
        decrypt(derive(code, unb64(info.salt), info.iterations, secret), info.wrappedKey, info.keyId)
    } catch (_: GeneralSecurityException) {
        null
    }

    fun seal(content: NoteContent, key: ByteArray): Sealed =
        encrypt(key, NoteJson.encodeToString(NoteContent.serializer(), content).toByteArray(), "content")

    fun open(sealed: Sealed, key: ByteArray): NoteContent =
        NoteJson.decodeFromString(NoteContent.serializer(), decrypt(key, sealed, "content").decodeToString())

    private fun derive(code: String, salt: ByteArray, iterations: Int, secret: SecuritySecret): ByteArray {
        val spec = PBEKeySpec(code.toCharArray(), salt, iterations, 256)
        val stretched = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Mac.getInstance("HmacSHA256")
            .apply { init(SecretKeySpec(secret.bytes, "HmacSHA256")) }.doFinal(stretched)
    }

    private fun encrypt(key: ByteArray, plain: ByteArray, context: String): Sealed {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        return Sealed(b64(iv), b64(cipher(Cipher.ENCRYPT_MODE, key, iv, context).doFinal(plain)))
    }

    private fun decrypt(key: ByteArray, sealed: Sealed, context: String): ByteArray =
        cipher(Cipher.DECRYPT_MODE, key, unb64(sealed.iv), context).doFinal(unb64(sealed.data))

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray, context: String) =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(context.toByteArray())
        }

    fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)
}
