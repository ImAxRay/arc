package io.github.imaxray.arc.library

/** How good a music file is, rarest first. Decides the glow behind a new song. */
enum class QualityTier { HI_RES, LOSSLESS, HIGH, STANDARD }

object SongQuality {
    private val lossless = setOf("FLAC", "WAV", "AIF", "AIFF", "ALAC", "APE", "WV", "DSF", "DFF")

    fun tier(format: String?, bits: Int?, sampleRate: Int?, kbps: Int?): QualityTier = when {
        format?.uppercase() in lossless -> if ((bits ?: 0) > 16 || (sampleRate ?: 0) > 48_000) QualityTier.HI_RES else QualityTier.LOSSLESS
        (kbps ?: 0) >= 256 -> QualityTier.HIGH
        else -> QualityTier.STANDARD
    }

    /** "FLAC 24/96", "FLAC 16/44.1", "MP3 320", or just the format when nothing more is known. */
    fun label(format: String?, bits: Int?, sampleRate: Int?, kbps: Int?): String {
        val name = format?.uppercase().orEmpty()
        return when {
            name in lossless && bits != null && sampleRate != null -> "$name $bits/${khz(sampleRate)}"
            name !in lossless && kbps != null -> "$name ${if (name == "MP3") kbps.coerceAtMost(320) else kbps}".trim()
            else -> name
        }
    }

    /** Average bitrate from the file size, which overshoots a little for files with a big cover inside. */
    fun kbps(bytes: Long, seconds: Int): Int? = if (bytes > 0 && seconds > 0) (bytes * 8 / seconds / 1000).toInt() else null

    private fun khz(rate: Int) = if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(java.util.Locale.ROOT, rate / 1000.0)
}
