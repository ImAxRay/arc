package io.github.imaxray.arc.lyrics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongMatchTest {
    private fun same(wantTitle: String, wantArtist: String, want: Int, title: String?, artist: String?, got: Int?) =
        SongMatch.isSame(wantTitle, wantArtist, want, title, artist, got)

    /** Real answers from KuGou, all within the length it allows. */
    @Test
    fun `another song of the same length is not the song`() {
        assertFalse(same("Midnight City", "M83", 244, "想见你想见你想见你", "八三夭乐团", 239))
        assertFalse(same("Династия", "Aikko", 150, "ДИНАСТИЯ (Explicit)", "Villian、madk1d", 150))
        assertFalse(same("Shape of You", "Ed Sheeran", 234, "The Seasons Op. 37b: June - Barcarole", "arkady sevidov", 234))
        assertFalse(same("Creep", "Radiohead", 238, "Yes I Am", "Radiohead", 238))
    }

    @Test
    fun `the song itself is found under its many spellings`() {
        assertTrue(same("Creep", "Radiohead", 238, "Creep (Explicit)", "Radiohead", 238))
        assertTrue(same("夜に駆ける", "YOASOBI", 261, "夜に駆ける - From THE FIRST TAKE", "YOASOBI", 261))
        assertTrue(same("серьезный сэм", "INSPACE, Aikko", 137, "Серьёзный сэм", "Aikko、INSPACE", 137))
        assertTrue(same("Halo", "Beyoncé", 261, "Halo", "Beyonce", 260))
        assertTrue(same("Aikko - Династия", "some channel", 150, "Династия", "Aikko", 150))
        assertTrue(same("Dynamite", "BTS", 199, "Dynamite", "BTS (防弹少年团)", 199))
        assertTrue(same("Song", "", 100, "Song", "Anyone", 100))
        assertTrue(same("Creep", "Radiohead - Topic", 238, "Creep", "Radiohead", 238))
        assertTrue(same("Closer (feat. Halsey)", "The Chainsmokers", 245, "Closer", "The Chainsmokers、Halsey", 244))
        assertTrue(same("Closer", "The Chainsmokers", 245, "Closer feat. Halsey", "The Chainsmokers", 244))
    }

    @Test
    fun `traditional and simplified Chinese are the same words`() {
        assertTrue(same("稻香", "周杰倫", 223, "稻香", "周杰伦", 218))
        assertTrue(same("說好不哭", "周杰倫", 222, "说好不哭", "周杰伦", 222))
        assertTrue(same("說好不哭", "Jay Chou", 222, "说好不哭", "周杰伦", 222))
        assertFalse(same("稻香", "周杰倫", 223, "晴天", "周杰伦", 223))
        assertFalse(same("稻香", "周杰倫", 223, "稻香", "林俊杰", 223))
    }

    @Test
    fun `a name in another alphabet needs the same title and length`() {
        assertTrue(same("稻香", "Jay Chou", 223, "稻香", "周杰伦", 223))
        assertFalse(same("稻香", "Jay Chou", 223, "稻香", "周杰伦", 230))
        assertFalse(same("Intro", "Muse", 60, "Intro", "Alt-J", 60))
    }

    @Test
    fun `a song without a name matches nothing`() {
        assertFalse(same("Creep", "Radiohead", 238, null, null, 238))
        assertFalse(same("", "Radiohead", 238, "Creep", "Radiohead", 238))
        assertTrue(same("(Intro)", "Muse", 60, "Intro", "Muse", 60))
    }
}
