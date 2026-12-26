package io.github.imaxray.arc.arc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every settings row must be findable by settings search, and every search hit must open a real page. */
class SettingsSearchIndexTest {
    private val root = File("src/main/kotlin/io/github/imaxray/arc")
    private val search = File(root, "arc/SettingsSearch.kt").readText()
    private val index = search.substring(search.indexOf("private val SETTINGS_INDEX"))

    // Rows that search can't or needn't open: the account dialog, the settings home itself, and labels.
    private val notSearchable =
        setOf(
            "more_content", "switch_youtube_channel", "yt_sync", "new_version_available",
            "arc_new_replay",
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

    // Keys on settings pages that aren't a setting with a row to go back to.
    private val notTracked =
        setOf(
            // the account sheet and sign-ins
            "AccountChannelHandleKey", "AccountEmailKey", "AccountNameKey", "DataSyncIdKey", "InnerTubeAuthUserKey", "InnerTubeCookieKey",
            "VisitorDataKey", "UseLoginForBrowse", "YtmSyncKey", "LastFMSessionKey", "LastFMUsernameKey", "DiscordAvatarKey", "DiscordNameKey", "DiscordUsernameKey",
            // notes the user closed, and what the new and recent lists remember
            "ArcUntitledNoteDismissedKey", "DiscordInfoDismissedKey", "SinceKey", "SeenKey", "HiddenKey",
            // Library's pills write it at every tap
            "ChipSortTypeKey",
        )

    @Test
    fun everySettingCountsAsRecentlyChanged() {
        val declaration = Regex("""val (\w+)(?:\s*:[^=\n]+)?\s*=\s*(?:androidx\.datastore\.preferences\.core\.)?\w+PreferencesKey\(""")
        val keys = root.walk().filter { it.extension == "kt" }.flatMap { file -> declaration.findAll(file.readText()).map { it.groupValues[1] } }.toSet()
        val used =
            settingsFiles()
                .flatMap { file -> file.readLines().filterNot { it.startsWith("import ") } }
                .flatMap { line -> Regex("""\w+""").findAll(line).map { it.value } }
                .filter { it in keys && it.first().isUpperCase() }
                .toSet()
        assertTrue("found too few settings (${used.size}): the key pattern changed?", used.size > 120)
        val tracked = Regex("""(\w+)\.name to R\.string\.(\w+)""").findAll(search).associate { it.groupValues[1] to it.groupValues[2] }
        assertTrue("Settings missing from TRACKED_SETTINGS: ${used - tracked.keys - notTracked}", (used - tracked.keys - notTracked).isEmpty())
        val lost = tracked.values.filter { "SettingsEntry(R.string.$it," !in index }
        assertTrue("TRACKED_SETTINGS names rows SETTINGS_INDEX lacks: $lost", lost.isEmpty())
    }

    @Test
    fun everyNewSettingOpensARowWithItsTag() {
        val entries = Regex("""Entry\("(\w+)", R\.string\.(\w+)""").findAll(File(root, "arc/NewSettings.kt").readText()).associate { it.groupValues[1] to it.groupValues[2] }
        val tags = settingsFiles().flatMap { file -> Regex("""newId = "(\w+)"""").findAll(file.readText()).map { it.groupValues[1] } }.toSet()
        assertEquals(entries.keys, tags)
        assertTrue(entries.values.all { "SettingsEntry(R.string.$it," in index })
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

    @Test
    fun noDuplicateTitlesInIndex() {
        val titles = Regex("""SettingsEntry\(R\.string\.(\w+)""").findAll(index).map { it.groupValues[1] }.toList()
        val duplicates = titles.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        assertTrue("Duplicate titles in SETTINGS_INDEX: $duplicates", duplicates.isEmpty())
    }

    @Test
    fun queryMatchesWordsAcrossTitleSectionAndKeywords() {
        assertTrue(matchesSettingsQuery("link", "Open supported links", "App", emptyList()))
        assertTrue(matchesSettingsQuery("open links", "Open supported links", "App", emptyList()))
        assertTrue(matchesSettingsQuery("last.fm scrobbling", "Enable scrobbling", "Last.fm integration", emptyList()))
        assertTrue(matchesSettingsQuery("pure black", "Theme Mode", "Appearance", listOf("dark", "pure black")))
        assertTrue(!matchesSettingsQuery("open zebra", "Open supported links", "App", emptyList()))
        assertTrue(
            settingsSearchRank("last.fm", "Last.fm integration") <
                settingsSearchRank("last.fm", "Enable scrobbling"),
        )
    }
}
