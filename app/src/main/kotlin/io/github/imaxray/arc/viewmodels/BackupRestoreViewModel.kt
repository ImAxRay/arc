/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.viewmodels

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import io.github.imaxray.arc.innertube.utils.parseCookieString
import io.github.imaxray.arc.innertube.utils.sha1
import io.github.imaxray.arc.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import io.github.imaxray.arc.utils.ArcHttp
import io.github.imaxray.arc.constants.AccountChannelHandleKey
import io.github.imaxray.arc.constants.AccountEmailKey
import io.github.imaxray.arc.constants.AccountNameKey
import io.github.imaxray.arc.constants.DataSyncIdKey
import io.github.imaxray.arc.constants.InnerTubeAuthUserKey
import io.github.imaxray.arc.constants.InnerTubeCookieKey
import io.github.imaxray.arc.constants.VisitorDataKey
import io.github.imaxray.arc.db.InternalDatabase
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.db.entities.ArtistEntity
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.db.entities.SongEntity
import io.github.imaxray.arc.extensions.div
import io.github.imaxray.arc.extensions.tryOrNull
import io.github.imaxray.arc.extensions.zipInputStream
import io.github.imaxray.arc.extensions.zipOutputStream
import io.github.imaxray.arc.playback.MusicService
import io.github.imaxray.arc.playback.MusicService.Companion.PERSISTENT_AUTOMIX_FILE
import io.github.imaxray.arc.playback.MusicService.Companion.PERSISTENT_PLAYER_STATE_FILE
import io.github.imaxray.arc.playback.MusicService.Companion.PERSISTENT_QUEUE_FILE
import io.github.imaxray.arc.utils.reportException
import io.github.imaxray.arc.utils.ArtistNameAliases
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import javax.inject.Inject

data class BackupPreviewInfo(
    val hasAuthData: Boolean = false,
    val accountName: String? = null,
    val accountEmail: String? = null,
    val accountImageUrl: String? = null,
    val cookie: String? = null,
)

data class CsvImportState(
    val previewRows: List<List<String>> = emptyList(),
    val artistColumnIndex: Int = 0,
    val titleColumnIndex: Int = 1,
    val urlColumnIndex: Int = -1,
    val hasHeader: Boolean = true,
)

data class ConvertedSongLog(
    val title: String,
    val artists: String,
)

@HiltViewModel
class BackupRestoreViewModel @Inject constructor(
    val database: MusicDatabase,
) : ViewModel() {
    fun backup(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        // NonCancellable: leaving the screen must not cut the zip short
        viewModelScope.launch(Dispatchers.IO + NonCancellable) {
            runCatching {
                (appContext.contentResolver.openOutputStream(uri) ?: error("Could not open the backup file")).use {
                    it.buffered().zipOutputStream().use { outputStream ->
                        (appContext.filesDir / "datastore" / SETTINGS_FILENAME).inputStream().buffered()
                            .use { inputStream ->
                                outputStream.putNextEntry(ZipEntry(SETTINGS_FILENAME))
                                inputStream.copyTo(outputStream)
                            }
                        outputStream.putNextEntry(ZipEntry(ArtistNameAliases.BACKUP_FILENAME))
                        outputStream.write(ArtistNameAliases.serialize().encodeToByteArray())
                        BACKED_UP_FILES.map { appContext.filesDir / it }.filter { it.exists() }.forEach { root ->
                            root.walkTopDown().filter { it.isFile }.forEach { file ->
                                outputStream.putNextEntry(ZipEntry(FILES_PREFIX + file.relativeTo(appContext.filesDir).invariantSeparatorsPath))
                                file.inputStream().use { it.copyTo(outputStream) }
                            }
                        }
                        BACKED_UP_PREFS.map { appContext.sharedPrefsDir() / "$it.xml" }.filter { it.isFile }.forEach { file ->
                            outputStream.putNextEntry(ZipEntry(PREFS_PREFIX + file.name))
                            file.inputStream().use { it.copyTo(outputStream) }
                        }
                        database.checkpoint()
                        val dbPath = database.openHelper.writableDatabase.path
                        if (dbPath != null) {
                            FileInputStream(dbPath).use { inputStream ->
                                outputStream.putNextEntry(ZipEntry(InternalDatabase.DB_NAME))
                                inputStream.copyTo(outputStream)
                            }
                            val walFile = File("$dbPath-wal")
                            if (walFile.exists()) {
                                FileInputStream(walFile).use { inputStream ->
                                    outputStream.putNextEntry(ZipEntry("${InternalDatabase.DB_NAME}-wal"))
                                    inputStream.copyTo(outputStream)
                                }
                            }
                            val shmFile = File("$dbPath-shm")
                            if (shmFile.exists()) {
                                FileInputStream(shmFile).use { inputStream ->
                                    outputStream.putNextEntry(ZipEntry("${InternalDatabase.DB_NAME}-shm"))
                                    inputStream.copyTo(outputStream)
                                }
                            }
                        }
                    }
                }
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, R.string.backup_create_success, Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                reportException(it)
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, R.string.backup_create_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun restore(context: Context, uri: Uri, clearAuthData: Boolean = false) {
        val restoreDbName = "restored_${InternalDatabase.DB_NAME}"
        val restoreDbPath = context.getDatabasePath(restoreDbName).absolutePath
        val tempSettings = File(context.filesDir, "datastore/$SETTINGS_FILENAME.restore")
        val stageSettings = File(context.filesDir, "datastore/${SETTINGS_FILENAME.removeSuffix(".preferences_pb")}.stage.preferences_pb")
        val staged = context.cacheDir / "restore_extras"

        // The unpacked backup holds the login; none of it may stay behind, however the restore ends.
        fun deleteUnpacked() {
            File(restoreDbPath).delete()
            File("$restoreDbPath-wal").delete()
            File("$restoreDbPath-shm").delete()
            tempSettings.delete()
            stageSettings.delete()
            staged.deleteRecursively()
        }

        fun restartApp() {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            context.startActivity(intent)
            Runtime.getRuntime().exit(0)
        }

        // Run in viewModelScope to allow suspending
        viewModelScope.launch(Dispatchers.IO) {
            var databaseClosed = false

            suspend fun showFailed() {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, R.string.restore_failed, Toast.LENGTH_SHORT).show()
                }
                if (databaseClosed) {
                    // The app can't go on with its database closed; the pause lets the message be read.
                    delay(2000)
                    deleteUnpacked()
                    restartApp()
                }
            }

            runCatching {
                Timber.tag("RESTORE").i("Starting restore from URI: $uri, clearAuthData: $clearAuthData")

                val currentDbPath = database.openHelper.writableDatabase.path
                if (currentDbPath == null) {
                    Timber.tag("RESTORE").e("Database path is null, cannot restore")
                    return@launch
                }

                deleteUnpacked()

                var foundDb = false
                var foundSettings = false
                var restoredArtistNameAliases: Map<String, String>? = null

                context.applicationContext.contentResolver.openInputStream(uri)?.use { raw ->
                    raw.zipInputStream().use { inputStream ->
                        var entry = tryOrNull { inputStream.nextEntry }
                        while (entry != null) {
                            Timber.tag("RESTORE").i("Found zip entry: ${entry.name}")
                            when (entry.name) {
                                SETTINGS_FILENAME -> {
                                    foundSettings = true
                                    tempSettings.outputStream().use { it.write(inputStream.readBytes()) }
                                }
                                ArtistNameAliases.BACKUP_FILENAME -> {
                                    restoredArtistNameAliases =
                                        ArtistNameAliases.deserialize(inputStream.readBytes().decodeToString())
                                }
                                InternalDatabase.DB_NAME -> {
                                    foundDb = true
                                    FileOutputStream(restoreDbPath).use { inputStream.copyTo(it) }
                                }
                                "${InternalDatabase.DB_NAME}-wal" -> {
                                    // Skip WAL — we'll open cleanly
                                }
                                "${InternalDatabase.DB_NAME}-shm" -> {
                                    // Skip SHM — we'll open cleanly
                                }
                                else -> stagedTarget(staged, entry.name)?.let { target ->
                                    target.parentFile?.mkdirs()
                                    FileOutputStream(target).use { inputStream.copyTo(it) }
                                } ?: Timber.tag("RESTORE").i("Skipping unexpected entry: ${entry.name}")
                            }
                            entry = tryOrNull { inputStream.nextEntry }
                        }
                    }
                } ?: run {
                    Timber.tag("RESTORE").e("Could not open input stream for uri: $uri")
                    return@launch
                }

                if (!foundDb && !foundSettings) {
                    Timber.tag("RESTORE").w("No expected entries found in archive")
                    kotlinx.coroutines.withContext(Dispatchers.Main) {
                        Toast.makeText(context, R.string.restore_failed, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                var backupDbVersion = -1
                var currentDbVersion = -1
                if (foundDb) {
                    // Read backup DB version using raw SQLite (no Room involvement)
                    backupDbVersion = InternalDatabase.readDatabaseVersion(restoreDbPath)
                    if (backupDbVersion <= 0) {
                        Timber.tag("RESTORE").e("Cannot read backup database version")
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            Toast.makeText(context, R.string.restore_database_incompatible, Toast.LENGTH_LONG).show()
                        }
                        return@launch
                    }
                    // Read current database version dynamically — this matches whatever Room
                    // annotation says, even when the schema version changes in future builds.
                    currentDbVersion = database.openHelper.writableDatabase.version
                    if (backupDbVersion > currentDbVersion) {
                        Timber.tag("RESTORE").w(
                            "Backup DB version $backupDbVersion > current $currentDbVersion, incompatible"
                        )
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            Toast.makeText(context, R.string.restore_database_incompatible, Toast.LENGTH_LONG).show()
                        }
                        return@launch
                    }
                }

                // === Proceed with restore ===

                // 1. Stop service first — ensures no pending DB writes during swap
                context.stopService(Intent(context, MusicService::class.java))
                try {
                    kotlinx.coroutines.withTimeout(5000) {
                        MusicService.shutdownDeferred.await()
                    }
                } catch (e: Exception) {
                    Timber.e(e, "Timeout waiting for MusicService to shutdown")
                }

                // 2. Close the database — all operations should be done by now
                database.close()
                databaseClosed = true

                // 3. Swap DB files — staged copy to avoid corrupting the live DB
                var dbSwapSucceeded = true
                if (foundDb) {
                    try {
                        val currentFile = File(currentDbPath)
                        val stagedFile = File("$currentDbPath.restore_staged")
                        val backupFile = File("$currentDbPath.restore_backup")

                        stagedFile.delete()
                        backupFile.delete()

                        File(restoreDbPath).copyTo(stagedFile, overwrite = true)

                        // Preserve current DB, promote staged, remove backup
                        if (!currentFile.renameTo(backupFile)) {
                            error("Failed to preserve current DB before restore")
                        }
                        if (!stagedFile.renameTo(currentFile)) {
                            // Rollback: restore the original
                            backupFile.renameTo(currentFile)
                            error("Failed to promote restored DB")
                        }
                        backupFile.delete()

                        // Delete stale WAL/SHM so the DB opens clean
                        File("$currentDbPath-wal").delete()
                        File("$currentDbPath-shm").delete()
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to swap DB files")
                        dbSwapSucceeded = false
                    }
                }

                if (dbSwapSucceeded) {
                    if (foundSettings) {
                        // If auth data needs clearing, strip auth keys from the temp file
                        // before copying to actualSettings. This avoids issues with
                        // DataStore's in-memory cache being stale after a raw file swap.
                        if (clearAuthData) {
                            runCatching {
                                // Open a temporary DataStore for the staged settings file
                                // to remove auth keys before promoting it to the live path.
                                stageSettings.delete()
                                tempSettings.copyTo(stageSettings, overwrite = true)

                                val stageDataStore =
                                    androidx.datastore.preferences.core.PreferenceDataStoreFactory.create {
                                        stageSettings
                                    }
                                kotlinx.coroutines.runBlocking {
                                    stageDataStore.edit { prefs ->
                                        prefs.remove(InnerTubeCookieKey)
                                        prefs.remove(VisitorDataKey)
                                        prefs.remove(DataSyncIdKey)
                                        prefs.remove(InnerTubeAuthUserKey)
                                        prefs.remove(AccountNameKey)
                                        prefs.remove(AccountEmailKey)
                                        prefs.remove(AccountChannelHandleKey)
                                    }
                                }

                                val actualSettings = File(
                                    context.filesDir,
                                    "datastore/$SETTINGS_FILENAME",
                                )
                                stageSettings.copyTo(actualSettings, overwrite = true)
                                stageSettings.delete()
                            }.onFailure {
                                Timber.tag("RESTORE").e(it, "Failed to clear auth from restored settings")
                                showFailed()
                                return@launch
                            }
                        } else {
                            val actualSettings = File(
                                context.filesDir,
                                "datastore/$SETTINGS_FILENAME",
                            )
                            tempSettings.copyTo(actualSettings, overwrite = true)
                        }
                    }

                    context.filesDir.resolve(PERSISTENT_QUEUE_FILE).delete()
                    context.filesDir.resolve(PERSISTENT_AUTOMIX_FILE).delete()
                    context.filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE).delete()
                    context.filesDir.resolve(HOME_DIAL_FILE).delete()
                    context.filesDir.resolve(HOME_DIAL_MOODS_FILE).delete()
                    ArtistNameAliases.restore(context, restoredArtistNameAliases.orEmpty())
                    (staged / "files").takeIf { it.isDirectory }?.let { files ->
                        files.listFiles()?.forEach { (context.filesDir / it.name).deleteRecursively() }
                        files.copyRecursively(context.filesDir, overwrite = true)
                    }
                    (staged / "shared_prefs").takeIf { it.isDirectory }?.copyRecursively(context.sharedPrefsDir(), overwrite = true)
                    deleteUnpacked()

                    // 4. Restart — Room will open the swapped DB and run migrations if needed
                    restartApp()
                } else {
                    showFailed()
                }
            }.onFailure {
                reportException(it)
                Timber.tag("RESTORE").e(it, "Restore failed unexpectedly")
                showFailed()
            }
        }.invokeOnCompletion { deleteUnpacked() }
    }

    suspend fun previewBackup(context: Context, uri: Uri): BackupPreviewInfo = withContext(Dispatchers.IO) {
        runCatching {
            context.applicationContext.contentResolver.openInputStream(uri)?.use { raw ->
                raw.zipInputStream().use { inputStream ->
                    var entry = tryOrNull { inputStream.nextEntry }
                    while (entry != null) {
                        if (entry.name == SETTINGS_FILENAME) {
                            val bytes = inputStream.readBytes()
                            val content = bytes.decodeToString(throwOnInvalidSequence = false)

                            // Check for auth data (SAPISID cookie indicates logged in)
                            val hasAuthData = content.contains("SAPISID=")

                            // Extract cookie string from backup
                            val cookie = if (hasAuthData) {
                                extractCookieFromPrefs(content)
                            } else null

                            val accountName = if (hasAuthData) {
                                extractAccountNameFromPrefs(content) ?: "YouTube Account"
                            } else null

                            return@withContext BackupPreviewInfo(
                                hasAuthData = hasAuthData,
                                accountName = accountName,
                                accountEmail = null,
                                accountImageUrl = null,
                                cookie = cookie,
                            )
                        }
                        entry = tryOrNull { inputStream.nextEntry }
                    }
                }
            }
            BackupPreviewInfo()
        }.getOrElse {
            Timber.tag("BACKUP_PREVIEW").e(it, "Failed to preview backup")
            BackupPreviewInfo()
        }
    }

    private fun extractAccountNameFromPrefs(content: String): String? {
        val sessionPattern = Regex("""(?:SESSION_INDEX|sessionIndex|session)_?\s*["':]*\s*(\d+)""")
        val index = sessionPattern.find(content)?.groupValues?.getOrNull(1)
        return if (index != null) "Account #$index" else null
    }

    private fun extractCookieFromPrefs(content: String): String? {
        // Find innerTubeCookie key and extract the cookie value.
        // The proto format has the key followed by type markers and then the string value.
        val keyMarker = "innerTubeCookie"
        val keyIndex = content.indexOf(keyMarker)
        if (keyIndex == -1) return null

        val afterKey = content.substring(keyIndex + keyMarker.length)

        // Cookie starts after some proto markers and contains semicolon-separated values.
        // Look for the first cookie key pattern like "__Secure-" or "HSID=" etc.
        val cookiePatterns = listOf("__Secure-", "HSID=", "SSID=", "SID=", "SAPISID=")
        var cookieStart = -1
        for (pattern in cookiePatterns) {
            val idx = afterKey.indexOf(pattern)
            if (idx != -1 && (cookieStart == -1 || idx < cookieStart)) {
                cookieStart = idx
            }
        }
        if (cookieStart == -1) return null

        // Find the end of the cookie (next control character or next key).
        val cookieContent = afterKey.substring(cookieStart)
        val cookieEnd = cookieContent.indexOfFirst {
            it.code < 32 && it != '\t' && it != '\n' && it != '\r'
        }

        val rawCookie = if (cookieEnd > 0) {
            cookieContent.substring(0, cookieEnd)
        } else {
            cookieContent.take(5000) // Reasonable max length
        }
        // Remove any control characters (newlines, etc.) that are invalid in HTTP headers.
        return rawCookie.replace(Regex("[\\x00-\\x1F\\x7F]"), "").trim()
    }

    suspend fun fetchAccountInfoFromBackup(cookie: String): BackupPreviewInfo? {
        return runCatching {
            // Parse cookie to get SAPISID for auth header
            val cookieMap = parseCookieString(cookie)
            val sapisid = cookieMap["SAPISID"] ?: return@runCatching null

            // Generate SAPISIDHASH auth header
            val origin = "https://music.youtube.com"
            val currentTime = System.currentTimeMillis() / 1000
            val sapisidHash = sha1("$currentTime $sapisid $origin")
            val authHeader = "SAPISIDHASH ${currentTime}_$sapisidHash"

            val requestBody = """{"context":{"client":{"clientName":"WEB_REMIX","clientVersion":"1.20240101.01.00"}}}"""
                .toRequestBody("application/json".toMediaType())

            val request = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/account/account_menu?prettyPrint=false")
                .post(requestBody)
                .header("Cookie", cookie)
                .header("Authorization", authHeader)
                .header("Origin", origin)
                .header("Referer", "$origin/")
                .header("X-Origin", origin)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .build()

            val responseBody =
                withContext(Dispatchers.IO) {
                    ArcHttp.client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) null else response.body?.string()
                    }
                } ?: return@runCatching null

            // Parse the JSON response
            val json = Json { ignoreUnknownKeys = true }
            val jsonResponse = json.parseToJsonElement(responseBody).jsonObject

            // Navigate to activeAccountHeaderRenderer
            val header = jsonResponse["actions"]
                ?.jsonArray?.getOrNull(0)
                ?.jsonObject?.get("openPopupAction")
                ?.jsonObject?.get("popup")
                ?.jsonObject?.get("multiPageMenuRenderer")
                ?.jsonObject?.get("header")
                ?.jsonObject?.get("activeAccountHeaderRenderer")
                ?.jsonObject

            if (header != null) {
                val name = header["accountName"]
                    ?.jsonObject?.get("runs")
                    ?.jsonArray?.getOrNull(0)
                    ?.jsonObject?.get("text")
                    ?.jsonPrimitive?.content

                val email = header["email"]
                    ?.jsonObject?.get("runs")
                    ?.jsonArray?.getOrNull(0)
                    ?.jsonObject?.get("text")
                    ?.jsonPrimitive?.content

                val thumbnailUrl = header["accountPhoto"]
                    ?.jsonObject?.get("thumbnails")
                    ?.jsonArray?.getOrNull(0)
                    ?.jsonObject?.get("url")
                    ?.jsonPrimitive?.content

                if (name != null) {
                    BackupPreviewInfo(
                        hasAuthData = true,
                        accountName = name,
                        accountEmail = email,
                        accountImageUrl = thumbnailUrl,
                        cookie = cookie,
                    )
                } else null
            } else null
        }.getOrElse {
            Timber.tag("BACKUP_PREVIEW").e(it, "Failed to fetch account info from backup")
            null
        }
    }

    /** Call from the main thread: reads on the IO dispatcher and shows a toast on failure. */
    suspend fun previewCsvFile(context: Context, uri: Uri): CsvImportState {
        val lines =
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.useLines { it.take(6).toList() }
                }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                Toast.makeText(context, "Failed to preview CSV file", Toast.LENGTH_SHORT).show()
                return CsvImportState()
            }
        return CsvImportState(
            previewRows = lines.map { parseCsvLine(it) },
            hasHeader = lines.firstOrNull()?.contains(",") == true,
        )
    }

    suspend fun importPlaylistFromCsv(
        context: Context,
        uri: Uri,
        columnMapping: CsvImportState,
        onProgress: (Int) -> Unit = {},
        onLogUpdate: (List<ConvertedSongLog>) -> Unit = {},
    ): ArrayList<Song> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val songs = arrayListOf<Song>()
        val recentLogs = mutableListOf<ConvertedSongLog>()

        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val lines = stream.bufferedReader().readLines()
                val startIndex = if (columnMapping.hasHeader) 1 else 0
                val totalLines = lines.size - startIndex

                lines.drop(startIndex).forEachIndexed { index, line ->
                    val parts = parseCsvLine(line)

                    if (parts.isNotEmpty()) {
                        if (columnMapping.artistColumnIndex < parts.size && columnMapping.titleColumnIndex < parts.size) {
                            val title = parts[columnMapping.titleColumnIndex].trim()
                            val artistStr = parts[columnMapping.artistColumnIndex].trim()

                            if (title.isNotEmpty() && artistStr.isNotEmpty()) {
                                val artists = artistStr.split(";", ",").map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .map { ArtistEntity(id = "", name = it) }

                                val mockSong = Song(
                                    song = SongEntity(
                                        id = "",
                                        title = title,
                                    ),
                                    artists = artists,
                                )
                                songs.add(mockSong)

                                val logEntry = ConvertedSongLog(
                                    title = title,
                                    artists = artists.joinToString(", ") { it.name },
                                )
                                recentLogs.add(0, logEntry)
                                if (recentLogs.size > 3) {
                                    recentLogs.removeAt(recentLogs.size - 1)
                                }
                                onLogUpdate(recentLogs.toList())
                            }
                        }
                    }

                    val progress = ((index + 1) * 100) / totalLines
                    onProgress(progress)
                }
            }
        }.onFailure {
            reportException(it)
        }

        songs
    }

    suspend fun importPlaylistFromCsv(context: Context, uri: Uri): ArrayList<Song> {
        return importPlaylistFromCsv(context, uri, CsvImportState())
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        var current = StringBuilder()
        var inQuotes = false

        for (char in line) {
            when {
                char == '"' -> inQuotes = !inQuotes
                char == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current = StringBuilder()
                }
                else -> current.append(char)
            }
        }
        result.add(current.toString())
        return result.map { it.trim().trim('"') }
    }

    /** Call from the main thread: reads on the IO dispatcher and shows a toast when nothing was found. */
    suspend fun loadM3UOnline(
        context: Context,
        uri: Uri,
    ): ArrayList<Song> {
        val songs = withContext(Dispatchers.IO) { readM3U(context, uri) }
        if (songs.isEmpty()) {
            Toast.makeText(
                context,
                "No songs found. Invalid file, or perhaps no song matches were found.",
                Toast.LENGTH_SHORT
            ).show()
        }
        return songs
    }

    private fun readM3U(context: Context, uri: Uri): ArrayList<Song> {
        val songs = ArrayList<Song>()

        runCatching {
            context.applicationContext.contentResolver.openInputStream(uri)?.use { stream ->
                val lines = stream.bufferedReader().readLines()
                if (lines.isNotEmpty() && lines.first().startsWith("#EXTM3U")) {
                    lines.forEachIndexed { _, rawLine ->
                        if (rawLine.startsWith("#EXTINF:")) {
                            val artists =
                                rawLine.substringAfter("#EXTINF:").substringAfter(',').substringBefore(" - ").split(';')
                            val title = rawLine.substringAfter("#EXTINF:").substringAfter(',').substringAfter(" - ")

                            val mockSong = Song(
                                song = SongEntity(
                                    id = "",
                                    title = title,
                                ),
                                artists = artists.map { ArtistEntity("", it) },
                            )
                            songs.add(mockSong)
                        }
                    }
                }
            }
        }
        return songs
    }

    private fun Context.sharedPrefsDir() = File(applicationInfo.dataDir, "shared_prefs")

    /** Where a backed-up Arc file is unpacked before the swap, or null for anything outside the known list. */
    private fun stagedTarget(staged: File, name: String): File? {
        if (name.contains("..")) return null
        return when {
            name.startsWith(FILES_PREFIX) -> name.removePrefix(FILES_PREFIX)
                .takeIf { path -> BACKED_UP_FILES.any { path == it || path.startsWith("$it/") } }
                ?.let { staged / "files" / it }
            name.startsWith(PREFS_PREFIX) -> name.removePrefix(PREFS_PREFIX)
                .takeIf { it.removeSuffix(".xml") in BACKED_UP_PREFS }
                ?.let { staged / "shared_prefs" / it }
            else -> null
        }
    }

    companion object {
        const val SETTINGS_FILENAME = "settings.preferences_pb"
        private const val FILES_PREFIX = "files/"
        private const val PREFS_PREFIX = "shared_prefs/"

        // Arc's own data outside the database and settings; caches, downloads and logins stay out.
        private val BACKED_UP_FILES = listOf(
            "arc-triage.txt",
            "arc-left-out.txt",
            "untitled-tracks.json",
            "untitled-titles.json",
            "motion-covers.json",
            "snippets",
            "bundled",
            "sync_snapshot_liked_songs",
            "sync_snapshot_library_songs",
            "sync_snapshot_liked_albums",
            "sync_snapshot_artists",
            "sync_snapshot_playlists",
        )
        private val BACKED_UP_PREFS = listOf("nanosonic_eq_profiles", "arc_usage", "arc_release_dates", "arc_release_tracks", "arc_ignored_artists", "arc_hidden_releases", "arc_dial")
    }
}
