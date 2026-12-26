package io.github.imaxray.arc.playback

import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.models.PersistPlayerState
import io.github.imaxray.arc.models.PersistQueue
import io.github.imaxray.arc.models.QueueData
import io.github.imaxray.arc.models.QueueType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.ObjectOutputStream
import java.io.Serializable

class SavedQueueInputStreamTest {
    private val queue = PersistQueue(
        title = "Mix",
        items = listOf(
            MediaMetadata(
                id = "a",
                title = "Съел деда",
                artists = listOf(MediaMetadata.Artist("x", "Artist")),
                duration = 180,
                album = MediaMetadata.Album("b", "Album"),
                liked = true,
            ),
            MediaMetadata(id = "c", title = "Second", artists = emptyList(), duration = -1),
        ),
        mediaItemIndex = 1,
        position = 42_000L,
        queueType = QueueType.YOUTUBE,
        queueData = QueueData.YouTubeData("endpoint", "more"),
    )

    @Test
    fun `reads a queue it saved itself`() = assertSame(queue, read(save(queue)))

    @Test
    fun `reads a queue saved under the old package`() {
        val old = underOldPackage(save(queue))
        assertFalse(String(old, Charsets.ISO_8859_1).contains("imaxray"))
        assertSame(queue, read(old))
    }

    @Test
    fun `reads a player state saved under the old package`() {
        val state = PersistPlayerState(true, 2, true, 0.5f, 42_000L, 1, 3, 7L)
        assertEquals(state, read(underOldPackage(save(state))))
    }

    private fun assertSame(expected: PersistQueue, actual: Any?) {
        actual as PersistQueue
        assertEquals(expected.copy(queueType = QueueType.LIST), actual.copy(queueType = QueueType.LIST))
        assertEquals(expected.queueType.javaClass, actual.queueType.javaClass)
    }

    private fun save(value: Serializable) =
        ByteArrayOutputStream().also { bytes -> ObjectOutputStream(bytes).use { it.writeObject(value) } }.toByteArray()

    private fun read(bytes: ByteArray) = SavedQueueInputStream(bytes.inputStream()).use { it.readObject() }

    /** Renames the classes in a saved stream and changes their version ids, which Java derives from the name. */
    private fun underOldPackage(bytes: ByteArray): ByteArray {
        var text = String(bytes, Charsets.ISO_8859_1)
        SAVED_CLASSES.forEach { name ->
            text = text.replace(utf("L${NEW.replace('.', '/')}$name;"), utf("L${OLD.replace('.', '/')}$name;"))
            listOf("$NEW$name" to "$OLD$name", "[L$NEW$name;" to "[L$OLD$name;").forEach { (new, old) ->
                val at = text.indexOf(utf(new))
                if (at >= 0) {
                    val versionId = at + utf(new).length
                    val changed = text.substring(versionId, versionId + 8).map { (it.code xor 1).toChar() }.joinToString("")
                    text = text.substring(0, at) + utf(old) + changed + text.substring(versionId + 8)
                }
            }
        }
        return text.toByteArray(Charsets.ISO_8859_1)
    }

    private fun utf(text: String) = "${(text.length / 256).toChar()}${(text.length % 256).toChar()}$text"

    private companion object {
        const val NEW = "io.github.imaxray.arc.models."
        const val OLD = "com.metrolist.music.models."
        val SAVED_CLASSES = listOf(
            "PersistQueue", "PersistPlayerState", "QueueType", "QueueType\$YOUTUBE", "QueueData",
            "QueueData\$YouTubeData", "MediaMetadata", "MediaMetadata\$Artist", "MediaMetadata\$Album",
        )
    }
}
