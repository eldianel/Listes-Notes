package com.eldianel.listesnotes.settings

import android.content.Context
import androidx.core.content.edit
import com.eldianel.listesnotes.data.NoteJson
import com.eldianel.listesnotes.data.SortMode
import com.eldianel.listesnotes.data.ViewMode
import com.eldianel.listesnotes.security.SecretBox
import com.eldianel.listesnotes.sync.WebDavConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

enum class SizeOption(val label: String, val textSp: Int, val rowPaddingDp: Int) {
    SMALL("Petite", 14, 6),
    MEDIUM("Moyenne", 17, 11),
    LARGE("Grande", 22, 17),
}

val DefaultPalette: List<Int> = listOf(
    0xFFC62828, 0xFFE64A19, 0xFFF08C00, 0xFFF2B705, 0xFFD9C62B, 0xFF9CB52E, 0xFF558B2F,
    0xFF1E7D4F, 0xFF159A8C, 0xFF1F6F78, 0xFF2FA4C7, 0xFF2979C9, 0xFF2F4B9B, 0xFF5B4BB5,
    0xFF8446A6, 0xFFB03A8C, 0xFFE0669A, 0xFFF0A79A, 0xFF8D5B3F, 0xFF6B7780, 0xFF2B3238,
).map { it.toInt() }

@Serializable
data class NasAccount(
    val url: String,
    val user: String,
    val encryptedPassword: String,
    val folder: String,
    val trustedCert: String? = null,
)

@Serializable
data class Settings(
    /** `null` : comme le téléphone, tant que l'utilisateur n'a pas choisi. */
    val dark: Boolean? = null,
    val fontSize: SizeOption = SizeOption.MEDIUM,
    val itemSize: SizeOption = SizeOption.MEDIUM,
    val sort: SortMode = SortMode.ALPHABETICAL,
    val view: ViewMode = ViewMode.DETAIL,
    val autoSync: Boolean = true,
    val palette: List<Int> = DefaultPalette,
    val nas: NasAccount? = null,
    val lastSync: Long? = null,
    val securityKeyShown: Boolean = false,
) {
    fun color(index: Int) = palette.getOrElse(index) { palette[0] }
}

class SettingsStore(context: Context, private val box: SecretBox) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(
        prefs.getString(KEY, null)
            ?.let { runCatching { NoteJson.decodeFromString(Settings.serializer(), it) }.getOrNull() }
            ?.let { if (it.palette.size == DefaultPalette.size) it else it.copy(palette = DefaultPalette) }
            ?: Settings()
    )
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    @Synchronized
    fun update(change: (Settings) -> Settings) {
        val next = change(_settings.value)
        _settings.value = next
        prefs.edit { putString(KEY, NoteJson.encodeToString(Settings.serializer(), next)) }
    }

    fun saveNas(config: WebDavConfig) = update {
        it.copy(nas = NasAccount(config.url, config.user, box.encrypt(config.password), config.folder, config.trustedCert))
    }

    fun nasConfig(): WebDavConfig? = settings.value.nas?.let { nas ->
        box.decrypt(nas.encryptedPassword)?.let { WebDavConfig(nas.url, nas.user, it, nas.folder, nas.trustedCert) }
    }

    private companion object { const val KEY = "json" }
}
