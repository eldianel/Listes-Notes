package com.eldianel.listesnotes.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import com.eldianel.listesnotes.data.NoteJson
import com.eldianel.listesnotes.data.writeAtomically
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private fun keystore() = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

/** Chiffre de petits textes avec une clé qui ne quitte pas le téléphone. */
interface SecretBox {
    fun encrypt(plain: String): String
    /** `null` si le texte ne peut plus être déchiffré. */
    fun decrypt(cipherText: String): String?
}

class KeystoreBox : SecretBox {
    private fun key(): SecretKey {
        (keystore().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return NoteCrypto.b64(c.iv) + ":" + NoteCrypto.b64(c.doFinal(plain.toByteArray()))
    }

    override fun decrypt(cipherText: String): String? = runCatching {
        val (iv, data) = cipherText.split(":").map(NoteCrypto::unb64)
        Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
            .doFinal(data).decodeToString()
    }.getOrNull()

    private companion object { const val ALIAS = "listes_notes_local" }
}

/** Clés de sécurité connues de ce téléphone. La première sert aux nouveaux verrous. */
class Keyring(private val file: File, private val box: SecretBox) {
    private val serializer = ListSerializer(String.serializer())
    private var cache: List<SecuritySecret>? = null

    @Synchronized
    private fun load(): List<SecuritySecret> = cache ?: run {
        val stored = if (!file.exists()) emptyList() else {
            val plain = box.decrypt(file.readText())
            if (plain == null) file.renameTo(File(file.path + ".illisible"))
            plain?.let { NoteJson.decodeFromString(serializer, it) }.orEmpty()
                .map { SecuritySecret(NoteCrypto.unb64(it)) }
        }
        stored.also { cache = it }
    }

    private fun save(secrets: List<SecuritySecret>) {
        file.writeAtomically(
            box.encrypt(NoteJson.encodeToString(serializer, secrets.map { NoteCrypto.b64(it.bytes) }))
        )
        cache = secrets
    }

    @Synchronized
    fun active(): SecuritySecret = load().firstOrNull() ?: SecuritySecret.random().also { save(listOf(it)) }

    @Synchronized
    fun find(id: String): SecuritySecret? = load().firstOrNull { it.id == id }

    /** Ajoute la clé d'un autre téléphone ; elle devient la clé principale. */
    @Synchronized
    fun import(secret: SecuritySecret) = save(listOf(secret) + load().filter { it.id != secret.id })
}

/**
 * Déverrouillage par empreinte. La clé publique chiffre la clé d'une note sans rien demander ;
 * la clé privée ne fonctionne qu'après une empreinte reconnue par Android.
 */
class FingerprintKeys(private val context: Context, private val file: File) {
    private val serializer = MapSerializer(String.serializer(), String.serializer())
    private val oaep = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)

    fun isAvailable() =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    @Synchronized
    private fun wraps(): Map<String, String> =
        runCatching { NoteJson.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyMap())

    @Synchronized
    private fun save(wraps: Map<String, String>) = file.writeAtomically(NoteJson.encodeToString(serializer, wraps))

    fun canUnlock(keyId: String) = isAvailable() && keyId in wraps()

    /** Associe la note à l'empreinte. Sans effet si le téléphone n'en a pas. */
    fun enroll(keyId: String, noteKey: ByteArray) {
        if (!isAvailable() || keyId in wraps()) return
        runCatching {
            val public = keystore().getCertificate(ALIAS)?.publicKey ?: generate()
            // Clé recréée hors du Keystore, qui refuserait sinon de chiffrer sans empreinte.
            val open = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(public.encoded))
            val wrapped = cipher().apply { init(Cipher.ENCRYPT_MODE, open, oaep) }.doFinal(noteKey)
            save(wraps() + (keyId to NoteCrypto.b64(wrapped)))
        }
    }

    /** Opération à faire approuver par l'empreinte, ou `null` si elle n'est plus utilisable. */
    fun startUnlock(): Cipher? = try {
        cipher().apply { init(Cipher.DECRYPT_MODE, keystore().getKey(ALIAS, null) as PrivateKey, oaep) }
    } catch (_: KeyPermanentlyInvalidatedException) {
        // Une empreinte a été ajoutée au téléphone : Android annule l'ancienne clé.
        reset()
        null
    } catch (_: Exception) {
        null
    }

    fun finishUnlock(approved: Cipher, keyId: String): ByteArray? = runCatching {
        approved.doFinal(NoteCrypto.unb64(wraps().getValue(keyId)))
    }.getOrNull()

    fun forget(keyId: String) {
        if (keyId in wraps()) save(wraps() - keyId)
    }

    private fun reset() {
        runCatching { keystore().deleteEntry(ALIAS) }
        save(emptyMap())
    }

    private fun cipher() = Cipher.getInstance("RSA/ECB/OAEPPadding")

    private fun generate() = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE).apply {
        initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_DECRYPT)
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                .setKeySize(2048)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
        )
    }.generateKeyPair().public

    private companion object { const val ALIAS = "listes_notes_empreinte" }
}
