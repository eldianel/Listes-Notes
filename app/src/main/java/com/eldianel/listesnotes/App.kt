package com.eldianel.listesnotes

import android.app.Application
import com.eldianel.listesnotes.data.NoteStore
import com.eldianel.listesnotes.security.FingerprintKeys
import com.eldianel.listesnotes.security.Keyring
import com.eldianel.listesnotes.security.KeystoreBox
import com.eldianel.listesnotes.security.SecretBox
import com.eldianel.listesnotes.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

open class App : Application() {
    /** Survit à la fermeture des écrans, pour que les enregistrements se terminent. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    protected open fun createBox(): SecretBox = KeystoreBox()
    private val box by lazy { createBox() }

    val store by lazy { NoteStore(File(filesDir, "notes"), scope) }
    val settings by lazy { SettingsStore(this, box) }
    val keyring by lazy { Keyring(File(filesDir, "keys/securite"), box) }
    val fingerprints by lazy { FingerprintKeys(this, File(filesDir, "keys/empreintes.json")) }
}
