package io.github.imaxray.arc.library

/** The colour a letter has on the cover drawn for a song without one, as 0xRRGGBB. */
object LetterColors {
    private const val ORANGE = 0xE9822B
    private const val PURPLE = 0x6B4BA3
    private const val WARM_LIGHT = 0xF6E7B4
    private const val GREEN = 0x3F8F5B
    private const val BROWN = 0x7B4F33
    private const val PINK = 0xE58BB1
    private const val CREAM = 0xEFE7D6
    private const val BRICK = 0xC2492F
    private const val MUSTARD = 0xD8A733
    private const val TEAL = 0x2F7E84
    private const val BLUE = 0x4A6FA5
    private const val WINE = 0x7F2E49

    private val byLetter: Map<Char, Int> = buildMap {
        fun give(color: Int, letters: String) = letters.forEach { put(it, color) }
        // Letters that look alike in Latin and Cyrillic share a colour.
        give(ORANGE, "AУ" + "АY")
        give(PURPLE, "VZ" + "З")
        give(WARM_LIGHT, "L" + "ЛI")
        give(GREEN, "EF" + "ЕЁЭ")
        give(BROWN, "BШФ" + "ВБЩ")
        give(PINK, "M" + "М")
        give(CREAM, "X" + "ХOОЪЬ")
        give(BRICK, "RKКЯ")
        give(MUSTARD, "CСUЮЫJ")
        give(TEAL, "HНSГGЦ")
        give(BLUE, "TТDДPРПN")
        give(WINE, "WQЖЧИЙ")
    }

    private const val DARK_GROUND_MIN = 110.0

    private val palette = listOf(ORANGE, PURPLE, GREEN, BROWN, PINK, CREAM, BRICK, MUSTARD, TEAL, BLUE, WINE, WARM_LIGHT)

    fun of(letter: Char): Int = byLetter[letter.uppercaseChar()] ?: palette[letter.uppercaseChar().code % palette.size]

    /** The letters and digits of [title]; a title of only signs gives "♪". */
    fun lettersOf(title: String): String = title.filter { it.isLetterOrDigit() }.uppercase().ifEmpty { "♪" }

    /** The two colours of a cover, never alike: the title's first letter, and the artist's, so one artist's songs share it. */
    fun coverOf(title: String, artist: String): List<Int> =
        (listOf(of(lettersOf(title)[0])) + artist.filter { it.isLetterOrDigit() }.map(::of) + palette).distinct().take(2)

    /** [color] light enough to read as a letter on a near-black ground. */
    fun onDark(color: Int): Int {
        fun part(shift: Int) = color shr shift and 0xFF
        val light = 0.299 * part(16) + 0.587 * part(8) + 0.114 * part(0)
        if (light >= DARK_GROUND_MIN) return color
        val lift = (DARK_GROUND_MIN - light) / (255 - light)
        return listOf(16, 8, 0).sumOf { (part(it) + (255 - part(it)) * lift).toInt() shl it }
    }
}
