package dev.wliafdew.aureole.tv.data

import android.content.Context
import dev.wliafdew.aureole.tv.BuildConfig

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL)
            ?.trim()
            ?.trimEnd('/')
            ?.ifEmpty { DEFAULT_SERVER_URL }
            ?: DEFAULT_SERVER_URL
        set(value) {
            val cleaned = value.trim().trimEnd('/').ifEmpty { DEFAULT_SERVER_URL }
            prefs.edit().putString(KEY_SERVER_URL, cleaned).apply()
        }

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }
        set(value) {
            if (value.isNullOrBlank()) prefs.edit().remove(KEY_TOKEN).apply()
            else prefs.edit().putString(KEY_TOKEN, value.trim()).apply()
        }

    var userName: String?
        get() = prefs.getString(KEY_USER_NAME, null)
        set(value) {
            prefs.edit().putString(KEY_USER_NAME, value).apply()
        }

    /** Quality preset: "auto", "original", "1080p-8m", "720p-4m", "480p-1.2m". */
    var qualityPreset: String
        get() = prefs.getString(KEY_QUALITY, "auto") ?: "auto"
        set(value) {
            prefs.edit().putString(KEY_QUALITY, value).apply()
        }

    var preferredSubtitleLang: String?
        get() = prefs.getString(KEY_SUB_LANG, "vi")
        set(value) {
            if (value == null) prefs.edit().putString(KEY_SUB_LANG, "").apply()
            else prefs.edit().putString(KEY_SUB_LANG, value).apply()
        }

    val effectiveSubtitleLang: String?
        get() = prefs.getString(KEY_SUB_LANG, "vi")?.takeIf { it.isNotBlank() }

    var preferredAudioLang: String?
        get() = prefs.getString(KEY_AUDIO_LANG, null)?.takeIf { it.isNotBlank() }
        set(value) {
            if (value.isNullOrBlank()) prefs.edit().remove(KEY_AUDIO_LANG).apply()
            else prefs.edit().putString(KEY_AUDIO_LANG, value).apply()
        }

    fun isSignedIn(): Boolean = !token.isNullOrBlank()

    fun saveShowSubtitleChoice(showKey: String, languageOrOff: String) {
        prefs.edit().putString("$KEY_SHOW_SUB_PREFIX$showKey", languageOrOff).apply()
    }

    fun getShowSubtitleChoice(showKey: String): String? =
        prefs.getString("$KEY_SHOW_SUB_PREFIX$showKey", null)

    fun clearSession() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_USER_NAME)
            .apply()
    }

    companion object {
        /** Set at build time, see "Your server" in the README. */
        const val DEFAULT_SERVER_URL = BuildConfig.DEFAULT_SERVER_URL
        const val SUB_CHOICE_OFF = "__off__"
        private const val PREFS_NAME = "aureole_tv_session"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_TOKEN = "auth_token"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_QUALITY = "quality_preset"
        private const val KEY_SUB_LANG = "sub_lang"
        private const val KEY_AUDIO_LANG = "audio_lang"
        private const val KEY_SHOW_SUB_PREFIX = "show_sub_"
    }
}
