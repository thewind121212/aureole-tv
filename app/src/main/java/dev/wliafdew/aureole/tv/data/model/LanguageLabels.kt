package dev.wliafdew.aureole.tv.data.model

import java.util.Locale

data class LanguageOption(
    val code: String?,
    val labelVi: String,
)

/**
 * Vietnamese display names and language code matching (ISO 639-1 / 639-2).
 */
object LanguageLabels {
    val audioPreferenceOptions: List<LanguageOption> = listOf(
        LanguageOption(null, "Mặc định theo phim"),
        LanguageOption("vi", "Tiếng Việt"),
        LanguageOption("en", "Tiếng Anh"),
        LanguageOption("ja", "Tiếng Nhật"),
        LanguageOption("ko", "Tiếng Hàn"),
        LanguageOption("zh", "Tiếng Trung"),
        LanguageOption("fr", "Tiếng Pháp"),
        LanguageOption("th", "Tiếng Thái"),
    )

    val subtitlePreferenceOptions: List<LanguageOption> = listOf(
        LanguageOption("vi", "Tiếng Việt"),
        LanguageOption("en", "Tiếng Anh"),
        LanguageOption("ja", "Tiếng Nhật"),
        LanguageOption("ko", "Tiếng Hàn"),
        LanguageOption("zh", "Tiếng Trung"),
        LanguageOption(null, "Không tự bật phụ đề"),
    )

    fun normalizeCode(raw: String?): String {
        val code = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            code.isEmpty() -> ""
            code.startsWith("vi") -> "vi"
            code.startsWith("en") -> "en"
            code == "jpn" || code.startsWith("ja") -> "ja"
            code == "kor" || code.startsWith("ko") -> "ko"
            code in setOf("zh", "zho", "chi", "cmn", "yue") || code.startsWith("zh-") -> "zh"
            code in setOf("fr", "fre", "fra") -> "fr"
            code in setOf("de", "ger", "deu") -> "de"
            code in setOf("es", "spa") -> "es"
            code in setOf("th", "tha") -> "th"
            code in setOf("ru", "rus") -> "ru"
            code in setOf("it", "ita") -> "it"
            code in setOf("pt", "por") -> "pt"
            code in setOf("id", "ind") -> "id"
            code in setOf("hi", "hin") -> "hi"
            else -> code.take(3)
        }
    }

    fun matchesLanguage(trackCode: String?, preferredCode: String?): Boolean {
        val a = normalizeCode(trackCode)
        val b = normalizeCode(preferredCode)
        return a.isNotEmpty() && a == b
    }

    fun languageNameVi(code: String?): String? = when (normalizeCode(code)) {
        "vi" -> "Tiếng Việt"
        "en" -> "Tiếng Anh"
        "ja" -> "Tiếng Nhật"
        "ko" -> "Tiếng Hàn"
        "zh" -> "Tiếng Trung"
        "fr" -> "Tiếng Pháp"
        "de" -> "Tiếng Đức"
        "es" -> "Tiếng Tây Ban Nha"
        "th" -> "Tiếng Thái"
        "ru" -> "Tiếng Nga"
        "it" -> "Tiếng Ý"
        "pt" -> "Tiếng Bồ Đào Nha"
        "id" -> "Tiếng Indonesia"
        "hi" -> "Tiếng Hindi"
        "und", "" -> null
        else -> code?.uppercase(Locale.ROOT)
    }

    fun formatAudioTrack(track: AudioTrackResponse): String {
        val lang = languageNameVi(track.language)
        val channels = when (track.channels) {
            8 -> "7.1"
            6 -> "5.1"
            2 -> "2.0"
            1 -> "1.0"
            else -> track.channels?.let { "${it}ch" }
        }
        val codec = track.codecName.uppercase(Locale.ROOT).takeIf { it.isNotBlank() }
        val details = listOfNotNull(
            track.title?.takeIf { it.isNotBlank() && !it.equals(lang, ignoreCase = true) },
            listOfNotNull(codec, channels).joinToString(" ").takeIf { it.isNotBlank() },
        )
        val head = lang ?: track.label.ifBlank { "Kênh tiếng #${track.trackId + 1}" }
        return if (details.isEmpty()) head else "$head (${details.joinToString(" · ")})"
    }

    fun formatSubtitleTrack(track: SubtitleTrackResponse): String {
        val lang = languageNameVi(track.language)
        val title = track.title?.takeIf {
            it.isNotBlank() && !it.equals(lang, ignoreCase = true) && !it.equals(track.language, ignoreCase = true)
        }
        val forced = if (track.isForced) "Forced" else null
        val extras = listOfNotNull(title, forced)
        val head = lang ?: track.label.ifBlank { "Phụ đề #${track.trackId + 1}" }
        return if (extras.isEmpty()) head else "$head · ${extras.joinToString(" · ")}"
    }

    fun formatDuration(totalSecs: Double): String {
        val secs = totalSecs.toLong().coerceAtLeast(0L)
        val h = secs / 3600
        val m = (secs % 3600) / 60
        val s = secs % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun formatRemainingVi(remainingSecs: Double): String {
        val mins = (remainingSecs / 60.0).toInt().coerceAtLeast(1)
        val h = mins / 60
        val m = mins % 60
        return if (h > 0 && m > 0) "Còn ${h}g ${m}p"
        else if (h > 0) "Còn ${h}g"
        else "Còn ${m} phút"
    }
}
