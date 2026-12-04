package com.metrolist.music.arc

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every settings row must be findable by settings search, and every search hit must open a real page. */
class SettingsSearchIndexTest {
    private val root = File("src/main/kotlin/com/metrolist/music")
    private val search = File(root, "arc/SettingsSearch.kt").readText()
    private val index = search.substring(search.indexOf("private val SETTINGS_INDEX"))

    // Rows that search can't or needn't open: the account dialog, the settings home itself, and labels.
    private val notSearchable =
        setOf(
            "more_content", "switch_youtube_channel", "yt_sync", "new_version_available",
            "changelog", "default_links", "arc_new_replay",
            "arc_drive_no_folders", "arc_source_downloads", "arc_source_youtube", "version_format",
        )

    private fun settingsFiles() =
        File(root, "ui/screens/settings").walk().filter { it.extension == "kt" } +
            File(root, "arc").listFiles { f -> f.name.endsWith("Settings.kt") }.orEmpty().asSequence()

    private fun rowTitles(): Map<String, String> {
        val rows = mutableMapOf<String, String>()
        for (file in settingsFiles()) {
            val text = file.readText()
            Regex("""Material3SettingsItem\(""").findAll(text).forEach { m ->
                val head = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 600))
                Regex("""title\s*=\s*\{\s*Text\(\s*(?:text\s*=\s*)?stringResource\(\s*R\.string\.(\w+)""")
                    .find(head)?.let { rows[it.groupValues[1]] = file.name }
            }
            Regex("""switchItem\(\s*R\.drawable\.\w+,\s*R\.string\.(\w+)""").findAll(text).forEach {
                rows[it.groupValues[1]] = file.name
            }
        }
        return rows
    }

    @Test
    fun everySettingsRowIsInSearch() {
        val indexed = Regex("""SettingsEntry\(R\.string\.(\w+)""").findAll(index).map { it.groupValues[1] }.toSet()
        val rows = rowTitles()
        assertTrue("found too few settings rows (${rows.size}): the row pattern changed?", rows.size > 100)
        val missing = rows.filterKeys { it !in indexed && it !in notSearchable }
        assertTrue(
            "Settings rows missing from SETTINGS_INDEX in SettingsSearch.kt:\n" +
                missing.entries.joinToString("\n") { "  R.string.${it.key} (${it.value})" },
            missing.isEmpty(),
        )
    }

    @Test
    fun debugSearchFindsRows() {
        assertTrue("no SETTINGS_INDEX entry is marked debug = true", "debug = true" in index)
    }

    @Test
    fun everySearchRouteExists() {
        val nav = File(root, "ui/screens/NavigationBuilder.kt").readText()
        val routes = Regex("""composable\((?:route\s*=\s*)?"(settings[^"]*)"""").findAll(nav).map { it.groupValues[1] }.toSet()
        val used = Regex("""SettingsEntry\(R\.string\.\w+,\s*"([^"]+)"""").findAll(search).map { it.groupValues[1] }.toSet()
        val dead = used - routes
        assertTrue("Settings search opens routes that don't exist: $dead", dead.isEmpty())
    }
}
