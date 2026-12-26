package io.github.imaxray.arc.lyrics

import io.github.imaxray.arc.lyrics.LyricsUtils.romanize
import com.atilika.kuromoji.ipadic.Tokenizer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanizationDetectionTest {

    private val all = listOf(
        "Japanese", "Korean", "Chinese", "Hindi", "Punjabi", "Russian", "Ukrainian",
        "Serbian", "Bulgarian", "Belarusian", "Kyrgyz", "Macedonian",
    )

    private fun lrc(vararg lines: String) =
        lines.mapIndexed { i, l -> "[00:%02d.00]%s".format(i * 3, l) }.joinToString("\n")

    // the app downloads the dictionary; here it comes from the kuromoji jar
    private val tokenizer by lazy { Tokenizer() }

    private fun roman(song: String, line: String, byLine: Boolean = false) =
        runBlocking { romanize(song, line, all, byLine) { tokenizer } }

    @Test
    fun `japanese with kanji is read as japanese, not chinese`() {
        val song = lrc("夜に駆ける", "沈むように溶けてゆくように", "二人だけの空が広がる夜に")
        val r = roman(song, "夜に駆ける")
        assertNotNull(r)
        assertTrue("got $r", r!!.contains("ni"))
        val kanjiOnly = roman(song, "夜空")
        assertNotNull(kanjiOnly)
        assertTrue("got $kanjiOnly", !kanjiOnly!!.contains("ye"))
    }

    @Test
    fun `korean lines romanize and english lines in the same song stay alone`() {
        val song = lrc("Cause I know what you like boy", "너는 내 hype boy", "내가 니 hype boy")
        assertEquals("neoneun nae hype boy", roman(song, "너는 내 hype boy"))
        assertNull(roman(song, "Cause I know what you like boy"))
    }

    @Test
    fun `russian reads as russian even on lines without its own letters`() {
        val song = lrc("Я хочу быть с тобой", "Твоё имя давно стало другим", "Hello")
        val r = roman(song, "Твоё имя давно стало другим")
        assertNotNull(r)
        assertTrue("got $r", r!!.lowercase().startsWith("tvoyo"))
        val shared = roman(song, "Я хочу", byLine = true)
        assertNotNull(shared)
        assertNull(roman(song, "Hello"))
    }

    @Test
    fun `a small tsu doubles the consonant after it`() {
        assertEquals("gakkou", LyricsUtils.katakanaToRomaji("ガッコウ"))
        assertEquals("zasshi", LyricsUtils.katakanaToRomaji("ザッシ"))
        assertEquals("at", LyricsUtils.katakanaToRomaji("アッ", "タ"))
        assertEquals("a", LyricsUtils.katakanaToRomaji("アッ", "、"))
        assertEquals("a!", LyricsUtils.katakanaToRomaji("アッ!"))
    }

    @Test
    fun `chinese lyrics give pinyin`() {
        val song = lrc("我爱你", "你好吗")
        assertEquals("wo ai ni", roman(song, "我爱你"))
    }

    @Test
    fun `a disabled language is left alone`() = runBlocking {
        val song = lrc("너는 내 hype boy")
        assertNull(romanize(song, "너는 내 hype boy", listOf("Japanese"), false))
    }

    @Test
    fun `english line with stray cyrillic homoglyphs is not romanized into identical english`() {
        val song = lrc("Я хочу быть с тобой", "Hellо wоrld", "Stаy with me")
        assertNull(roman(song, "Hellо wоrld"))
        assertNull(roman(song, "Stаy with me"))
    }

    @Test
    fun `english line with case or punctuation differences after tokenization is suppressed`() {
        val song = lrc("夜に駆ける", "Don't stop!", "Feel the beat")
        assertNull(roman(song, "Don't stop!"))
        assertNull(roman(song, "Feel the beat"))
    }

    private fun romanNoDictionary(song: String, line: String) = runBlocking { romanize(song, line, all, false) }

    @Test
    fun `no letter of the original script is left in the latin line`() {
        val songs = mapOf(
            "japanese" to listOf("パーティーでフォークとナイフ", "ヴァイオリンを弾くウェンディ", "ねぇ、もうちょっと…", "時々、思い出す", "ｶﾗｵｹ行こう", "愛してるって言って！", "ずっと待ってた", "ジェットコースターみたいな恋", "ヶ月", "君はファンタスティック"),
            "korean" to listOf("안녕하세요 감사합니다", "몰라 몰라", "축하해 ㅋㅋㅋ", "같이 있는 좋아", "않고 싫어", "값이 없어", "愛해 forever", "괜찮아, 읽는 책"),
            "chinese" to listOf("我爱你，你好吗？", "對這個世界如果你有太多的抱怨", "想见你 (oh baby)", "绿色的月亮"),
            "hindi" to listOf("कमल नहीं करना", "तुम ही हो, अब तुम ही हो", "ज़िंदगी प्यार का गीत है", "ऑफिस में क्षमा और ज्ञान।", "दिल चाहता है"),
            "punjabi" to listOf("ਸੱਚ ਆਖਾਂ ਤੈਨੂੰ", "ਮੇਰਾ ਦਿਲ ਓਹਦੇ ਕੋਲ ਏ", "ਇੱਕ ਸ਼ਾਮ ਐਵੇਂ ਉੱਡ ਗਈ"),
            "russian" to listOf("Группа крови на рукаве", "Твоё имя, объятия и вьюга", "Династия"),
            "ukrainian" to listOf("Обійми мене, ґанок і їжак", "Я не здамся без бою є"),
            "belarusian" to listOf("Простыя словы ўсё", "Жыве Беларусь ў"),
            "serbian" to listOf("Ђурђевдан је, љубав и њива", "Џеп и ћуп"),
            "macedonian" to listOf("Ќе дојде ноќ ѓердан ѕвезда"),
            "bulgarian" to listOf("Облаче ле бяло, къде си"),
            "kyrgyz" to listOf("Өмүр таң сүйүү"),
        )
        val native = { c: Char -> c.isLetter() && Character.UnicodeScript.of(c.code) !in setOf(Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED) || c == 'ー' }
        for ((language, lines) in songs) {
            val song = lrc(*lines.toTypedArray())
            for (line in lines) {
                val read = roman(song, line)
                assertNotNull("$language: $line", read)
                assertTrue("$language: $line -> $read", read!!.none(native))
                assertTrue("$language, no dictionary: $line", romanNoDictionary(song, line).orEmpty().none(native))
            }
        }
    }

    @Test
    fun `without the dictionary a line with kanji is left out, one in kana is read`() {
        val song = lrc("夜に駆ける", "ずっとそばにいて")
        assertNull(romanNoDictionary(song, "夜に駆ける"))
        assertEquals("zuttosobaniite", romanNoDictionary(song, "ずっとそばにいて"))
    }

    @Test
    fun `korean letters that melt together are written once`() {
        val expected = mapOf(
            "합니다" to "hamnida", "몰라" to "molla", "축하해" to "chukhahae", "좋아" to "joa", "좋다" to "jota",
            "있는" to "inneun", "같이" to "gachi", "못해" to "mothae", "밖에" to "bakke", "신라" to "silla", "종로" to "jongno",
            "영어" to "yeongeo", "안녕" to "annyeong", "ㅋㅋ" to "kk",
        )
        for ((korean, latin) in expected) assertEquals(korean, latin, runBlocking { LyricsUtils.romanizeKorean(korean) })
    }

    @Test
    fun `hindi and punjabi get their unwritten vowels`() {
        val hindi = mapOf("कमल" to "kamal", "करना" to "karnaa", "नहीं" to "naheen", "न" to "na", "प्यार" to "pyaar", "संग" to "sang", "समझना" to "samajhnaa", "ज़िंदगी" to "zindgee", "दिल" to "dil", "ज्ञान" to "gyaan")
        for ((word, latin) in hindi) assertEquals(word, latin, runBlocking { LyricsUtils.romanizeHindi(word) })
        val punjabi = mapOf("ਸੱਚ" to "sacch", "ਆਖਾਂ" to "aakhaan", "ਦਿਲ" to "dil", "ਤੈਨੂੰ" to "tainoon", "ਸ਼ਾਮ" to "shaam")
        for ((word, latin) in punjabi) assertEquals(word, latin, runBlocking { LyricsUtils.romanizePunjabi(word) })
    }

    @Test
    fun `japanese particles sound as they are said`() {
        val song = lrc("君は空へ")
        assertEquals("kimi wa sora e", roman(song, "君は空へ"))
        assertEquals("aishi teru tte itte!", roman(song, "愛してるって言って！"))
    }

    @Test
    fun `a title that is all brackets is still searched for`() {
        assertEquals("(Intro)", LyricsUtils.cleanTitleForSearch("(Intro)"))
        assertEquals("Angel", LyricsUtils.cleanTitleForSearch("Angel (Remix)"))
    }
}
