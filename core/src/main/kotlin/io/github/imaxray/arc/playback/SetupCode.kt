package io.github.imaxray.arc.playback

import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The add-on setup inside a share link: the setup's JSON, gzipped, in URL-safe base64 without padding. It goes after
 * the link's `#`, which browsers never send to a server. Once links are out this format must keep reading.
 */
object SetupCode {
    fun encode(json: String): String {
        val bytes = java.io.ByteArrayOutputStream()
        GZIPOutputStream(bytes).use { it.write(json.toByteArray()) }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())
    }

    /** The setup JSON from a share link (`https://…#code`, `arcmusic://addons?d=code`), a bare code, or a setup file's text. */
    fun read(text: String): String? {
        val raw = text.trim()
        if (raw.startsWith("{")) return raw
        val code =
            when {
                '#' in raw -> raw.substringAfter('#')
                "d=" in raw -> raw.substringAfter("d=").substringBefore('&')
                else -> raw
            }
        return runCatching { GZIPInputStream(Base64.getUrlDecoder().decode(code).inputStream()).use { it.readBytes().decodeToString() } }.getOrNull()
    }
}
