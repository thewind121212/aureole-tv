package dev.wliafdew.aureole.tv.ui.player

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import dev.wliafdew.aureole.tv.data.model.ClientCapabilitiesDto
import dev.wliafdew.aureole.tv.data.model.ResolutionDto
import java.util.Locale

/**
 * Inspects Android's hardware MediaCodec decoders so weak Android TV boxes only
 * DirectPlay formats their hardware can actually decode smoothly, letting Aureole
 * transcode heavy 4K/HEVC/unsupported audio on the server instead.
 */
object DeviceCapabilities {

    fun detect(context: Context, forceH264Only: Boolean): ClientCapabilitiesDto {
        val dm = context.resources.displayMetrics
        val screenW = maxOf(dm.widthPixels, dm.heightPixels)
        val screenH = minOf(dm.widthPixels, dm.heightPixels)

        if (forceH264Only) {
            return ClientCapabilitiesDto(
                supportedVideoCodecs = listOf("H264"),
                supportedAudioCodecs = listOf("Aac", "Mp3"),
                supportedDirectContainers = emptyList(),
                maxResolution = ResolutionDto(
                    width = screenW.coerceIn(1280, 1920),
                    height = screenH.coerceIn(720, 1080),
                ),
            )
        }

        val codecs = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos }
            .getOrDefault(emptyArray())

        val videoCodecs = mutableListOf("H264")
        val hasHwHevc = hasHardwareDecoder(codecs, "video/hevc")
        if (hasHwHevc) videoCodecs += "Hevc"
        if (hasHardwareDecoder(codecs, "video/x-vnd.on2.vp9")) videoCodecs += "Vp9"
        if (hasHardwareDecoder(codecs, "video/av01")) videoCodecs += "Av1"

        val audioCodecs = mutableListOf("Aac", "Mp3", "Opus")
        if (hasAnyDecoder(codecs, "audio/ac3")) audioCodecs += "Ac3"
        if (hasAnyDecoder(codecs, "audio/eac3") || hasAnyDecoder(codecs, "audio/eac3-joc")) {
            audioCodecs += "Eac3"
        }

        // Only allow 4K direct play if the TV screen is > 1080p AND hardware HEVC exists.
        val maxRes = if (screenH > 1080 && hasHwHevc) {
            ResolutionDto(3840, 2160)
        } else {
            ResolutionDto(1920, 1080)
        }

        return ClientCapabilitiesDto(
            supportedVideoCodecs = videoCodecs,
            supportedAudioCodecs = audioCodecs,
            supportedDirectContainers = listOf("mp4", "m4v", "mkv", "matroska", "webm"),
            maxResolution = maxRes,
        )
    }

    private fun hasHardwareDecoder(codecs: Array<MediaCodecInfo>, mime: String): Boolean {
        return codecs.any { info ->
            if (info.isEncoder) return@any false
            if (!supportsMime(info, mime)) return@any false
            isHardwareCodec(info)
        }
    }

    private fun hasAnyDecoder(codecs: Array<MediaCodecInfo>, mime: String): Boolean {
        return codecs.any { info -> !info.isEncoder && supportsMime(info, mime) }
    }

    private fun supportsMime(info: MediaCodecInfo, mime: String): Boolean =
        info.supportedTypes.any { it.equals(mime, ignoreCase = true) }

    private fun isHardwareCodec(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated && !info.isSoftwareOnly
        }
        val name = info.name.lowercase(Locale.ROOT)
        return !name.startsWith("omx.google.") &&
            !name.startsWith("c2.android.") &&
            !name.contains("sw") &&
            !name.contains("ffmpeg")
    }
}
