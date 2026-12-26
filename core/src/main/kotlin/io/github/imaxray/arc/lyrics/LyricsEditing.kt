package io.github.imaxray.arc.lyrics

import java.util.Locale

enum class LyricsSyncKind {
    WORD_SYNCED,
    LINE_SYNCED,
    PLAIN,
}

enum class LyricsEffect(val tag: String) {
    SHOUT("{shout}"),
    BG("{bg}"),
    V1("{agent:v1}"),
    V2("{agent:v2}"),
    ALL("{agent:v1000}"),
    ;

    val isAgent: Boolean get() = tag.startsWith("{agent:")
}

data class TimingBlock(
    val text: String,
    val timeMs: Long? = null,
    val isBreak: Boolean = false,
    val originalTimeMs: Long? = timeMs,
    val freshlyStamped: Boolean = false,
    /** The `<word:start:end|...>` line that followed this one, holding its word timings. */
    val wordLine: String? = null,
) {
    fun effects(): Set<LyricsEffect> {
        if (isBreak || text.isBlank()) return emptySet()
        return LyricsEffect.entries.filterTo(linkedSetOf()) { text.contains(it.tag) }
    }

    fun displayText(): String {
        if (isBreak) return ""
        return text.replace(INLINE_EFFECT_TAGS, "").replace(ANY_WORD_TIME, "").trim()
    }

    fun withEffectToggled(effect: LyricsEffect): TimingBlock {
        if (isBreak) return this
        val (updated, _) = toggleLineEffectTag(text, 0, effect.tag)
        return copy(text = updated)
    }

    fun withEffectSet(effect: LyricsEffect, enabled: Boolean): TimingBlock {
        if (isBreak) return this
        val has = effect in effects()
        return when {
            enabled && !has -> withEffectToggled(effect)
            !enabled && has -> withEffectToggled(effect)
            else -> this
        }
    }

    fun withEffectsCleared(): TimingBlock {
        if (isBreak) return this
        return copy(text = text.replace(INLINE_EFFECT_TAGS, "").trim())
    }

    fun withTextReplaced(newCleanText: String): TimingBlock {
        if (isBreak || newCleanText.trim() == displayText()) return this
        val currentEffects = effects()
        val prefix = buildString {
            currentEffects.firstOrNull { it.isAgent }?.let { append(it.tag) }
            if (LyricsEffect.SHOUT in currentEffects) append(LyricsEffect.SHOUT.tag)
            if (LyricsEffect.BG in currentEffects) append(LyricsEffect.BG.tag)
        }
        return copy(text = prefix + newCleanText.trim(), wordLine = null)
    }

    fun withTimeShifted(deltaMs: Long): TimingBlock {
        val t = timeMs ?: return this
        return copy(timeMs = (t + deltaMs).coerceAtLeast(0L))
    }

    /** Restores this block's initial reference timestamp instead of erasing it when undoing. */
    fun withUndoRestored(): TimingBlock = copy(timeMs = originalTimeMs, freshlyStamped = false)
}

/**
 * Decides whether pressing Undo in timing mode should first rewind to retry the missed upcoming
 * line at [nextIndex] (keeping previous stamped lines intact) vs. step back and undo [nextIndex - 1].
 */
fun shouldRewindToRetryCurrentLine(
    blocks: List<TimingBlock>,
    nextIndex: Int,
    nowMs: Long,
    lastStampedIndex: Int,
    msSinceLastStamp: Long,
    justRetried: Boolean,
): Boolean {
    if (justRetried) return false
    if (nextIndex <= 0) return true
    val upcoming = blocks.getOrNull(nextIndex)
    // Playback already moved past the upcoming line's reference timestamp -> user missed its intro.
    if (upcoming?.timeMs != null && nowMs > upcoming.timeMs + 300L) return true
    // Haven't stamped the previous line recently (or jumped here manually) -> user missed upcoming line.
    if (lastStampedIndex != nextIndex - 1 || msSinceLastStamp > 2_500L) {
        val prevTime = blocks.getOrNull(nextIndex - 1)?.timeMs
        if (prevTime == null || nowMs > prevTime + 2_200L) return true
    }
    return false
}

/**
 * Computes where playback should rewind after undoing the block at [undoneIndex].
 * Prefers rewinding to the previous timed checkpoint (with a brief cue lead-in) so the user
 * hears the natural lead into the line they're about to re-stamp, falling back to -4s.
 */
fun computeUndoRewindTargetMs(
    blocks: List<TimingBlock>,
    undoneIndex: Int,
    undoneTimeMs: Long?,
    currentPosMs: Long,
): Long {
    val prevTimed = ((undoneIndex - 1).coerceAtMost(blocks.lastIndex) downTo 0)
        .firstNotNullOfOrNull { blocks[it].timeMs }
    return when {
        undoneTimeMs != null && prevTimed != null && (undoneTimeMs - prevTimed) in 1_000L..6_000L ->
            (prevTimed - 600L).coerceAtLeast(0L)
        undoneTimeMs != null ->
            (undoneTimeMs - 2_500L).coerceAtLeast(0L)
        prevTimed != null ->
            (prevTimed - 600L).coerceAtLeast(0L)
        else ->
            (currentPosMs - 4_000L).coerceAtLeast(0L)
    }
}

private val LEADING_LRC_TIME = Regex("""^\[(\d+):(\d{2})\.(\d{2,3})\]\s*""")
private val ANY_LRC_TIME = Regex("""\[\d+:\d{2}\.\d{2,3}\]\s*""")
private val ANY_WORD_TIME = Regex("""<\d+:\d{2}\.\d{2,3}>\s*""")

/** Arc's own word line, `<word:startSec:endSec|...>`. */
private val WORD_LINE = Regex("""(?m)^<.+:\d+(\.\d+)?:\d+(\.\d+)?>\s*$""")
/** Shifts every `start:end` pair (in seconds) of a `<word:start:end|...>` line by [shiftMs]. */
private fun shiftWordLine(line: String, shiftMs: Long): String {
    if (shiftMs == 0L) return line
    val shift = shiftMs / 1000.0
    return "<" + line.removeSurrounding("<", ">").split("|").joinToString("|") { word ->
        val parts = word.split(":")
        val start = parts.getOrNull(parts.size - 2)?.toDoubleOrNull()
        val end = parts.lastOrNull()?.toDoubleOrNull()
        if (parts.size < 3 || start == null || end == null) word
        else (parts.dropLast(2) + String.format(Locale.US, "%.3f", (start + shift).coerceAtLeast(0.0)) +
            String.format(Locale.US, "%.3f", (end + shift).coerceAtLeast(0.0))).joinToString(":")
    } + ">"
}

private val ANY_WORD_TIME_CAPTURE = Regex("""<(\d+):(\d{2})\.(\d{2,3})>""")
private val ANY_META_LINE = Regex("""^\[(ti|ar|al|by|re|ve|length|offset):.*\]$""", RegexOption.IGNORE_CASE)
private val INLINE_AGENT_TAG = Regex("""\{agent:[^}]+\}\s*""")
private val INLINE_EFFECT_TAGS = Regex("""\{(agent:[^}]+|bg|shout)\}\s*""")

/** Formats [ms] as `[mm:ss.xx]` for standard LRC lines. */
fun formatLrcTimestamp(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val minutes = clamped / 60_000L
    val seconds = (clamped % 60_000L) / 1000L
    val centis = (clamped % 1000L) / 10L
    return String.format(Locale.US, "[%02d:%02d.%02d]", minutes, seconds, centis)
}

/** Formats [ms] as `<mm:ss.xx>` for word-level rich sync tags. */
fun formatWordTimestamp(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val minutes = clamped / 60_000L
    val seconds = (clamped % 60_000L) / 1000L
    val centis = (clamped % 1000L) / 10L
    return String.format(Locale.US, "<%02d:%02d.%02d>", minutes, seconds, centis)
}

/** Formats [ms] as `mm:ss.xx` for timing UI badges. */
fun formatClockPrecise(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val minutes = clamped / 60_000L
    val seconds = (clamped % 60_000L) / 1000L
    val centis = (clamped % 1000L) / 10L
    return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
}

/** Classifies raw lyrics text as word-synced, line-synced, or plain. */
fun detectLyricsSyncKind(raw: String): LyricsSyncKind {
    if (raw.isBlank()) return LyricsSyncKind.PLAIN
    if (ANY_WORD_TIME.containsMatchIn(raw) || WORD_LINE.containsMatchIn(raw)) return LyricsSyncKind.WORD_SYNCED
    if (ANY_LRC_TIME.containsMatchIn(raw)) return LyricsSyncKind.LINE_SYNCED
    return LyricsSyncKind.PLAIN
}

/** Produces a clean human-readable preview free of raw timestamps and markup tags. */
fun readableLyricsPreview(raw: String): String {
    if (raw.isBlank()) return ""
    return raw.lines()
        .mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || ANY_META_LINE.matches(trimmed)) return@mapNotNull null
            if (trimmed.startsWith("<") && trimmed.endsWith(">") && trimmed.contains('|')) return@mapNotNull null
            val cleaned = trimmed
                .replace(Regex("""^\[bg:\s*(.*)\]$"""), "$1")
                .replace(ANY_LRC_TIME, "")
                .replace(Regex("""^v\d+:\s*"""), "")
                .replace(INLINE_EFFECT_TAGS, "")
                .replace(ANY_WORD_TIME, "")
                .trim()
            cleaned.takeIf { it.isNotEmpty() }
        }
        .joinToString("\n")
}

/** Strips `[mm:ss.xx]` and `<mm:ss.xx>` timestamps while preserving line text and `{effect}` markers. */
fun stripAllTimestamps(raw: String): String {
    return raw.lines()
        .mapNotNull { line ->
            val trimmed = line.trim()
            if (ANY_META_LINE.matches(trimmed)) return@mapNotNull null
            if (trimmed.startsWith("<") && trimmed.endsWith(">") && trimmed.contains('|')) return@mapNotNull null
            val stripped = trimmed
                .replace(ANY_LRC_TIME, "")
                .replace(ANY_WORD_TIME, "")
                .trim()
            stripped.takeIf { it.isNotEmpty() }
        }
        .joinToString("\n")
}

/**
 * Stamps or replaces the `[mm:ss.xx]` timestamp at the start of the line containing [cursor],
 * returning the updated text and a sensible new cursor position.
 */
fun stampLineWithTime(text: String, cursor: Int, timeMs: Long): Pair<String, Int> {
    val safeCursor = cursor.coerceIn(0, text.length)
    val lineStart = text.lastIndexOf('\n', (safeCursor - 1).coerceAtLeast(0)).let { if (it < 0 || safeCursor == 0) 0 else it + 1 }
    val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
    val line = text.substring(lineStart, lineEnd)
    val stamp = formatLrcTimestamp(timeMs)
    val existing = LEADING_LRC_TIME.find(line)
    val newLine = if (existing != null) {
        stamp + line.substring(existing.range.last + 1)
    } else {
        stamp + line
    }
    val delta = newLine.length - line.length
    val updated = text.substring(0, lineStart) + newLine + text.substring(lineEnd)
    val newCursor = (safeCursor + delta).coerceIn(lineStart + stamp.length, lineStart + newLine.length)
    return updated to newCursor
}

/**
 * Toggles an effect tag (`{shout}`, `{bg}`, or `{agent:v1}` / `{agent:v2}` / `{agent:v1000}`) on the
 * line containing [cursor], placing it cleanly immediately after any leading `[mm:ss.xx]` timestamp.
 * Agent tags replace any existing `{agent:...}` tag on that line; toggling the same tag removes it.
 */
fun toggleLineEffectTag(text: String, cursor: Int, tag: String): Pair<String, Int> {
    val safeCursor = cursor.coerceIn(0, text.length)
    val lineStart = text.lastIndexOf('\n', (safeCursor - 1).coerceAtLeast(0)).let { if (it < 0 || safeCursor == 0) 0 else it + 1 }
    val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
    val line = text.substring(lineStart, lineEnd)

    val timeMatch = LEADING_LRC_TIME.find(line)
    val prefix = timeMatch?.value ?: ""
    val body = line.substring(prefix.length)

    val newBody = when {
        tag.startsWith("{agent:") -> {
            val existing = INLINE_AGENT_TAG.find(body)
            if (existing != null && existing.value.trim() == tag) {
                body.removeRange(existing.range)
            } else if (existing != null) {
                body.replaceRange(existing.range, tag)
            } else {
                tag + body
            }
        }
        else -> {
            val escaped = Regex.escape(tag)
            val existing = Regex("""$escaped\s*""").find(body)
            if (existing != null) {
                body.removeRange(existing.range)
            } else {
                // Keep {agent:...} first if present so lines stay clean and predictable
                val agentMatch = INLINE_AGENT_TAG.find(body)
                if (agentMatch != null && agentMatch.range.first == 0) {
                    body.substring(0, agentMatch.range.last + 1) + tag + body.substring(agentMatch.range.last + 1)
                } else {
                    tag + body
                }
            }
        }
    }

    val newLine = prefix + newBody
    val delta = newLine.length - line.length
    val updated = text.substring(0, lineStart) + newLine + text.substring(lineEnd)
    val newCursor = (safeCursor + delta).coerceIn(lineStart, lineStart + newLine.length)
    return updated to newCursor
}

/** Inserts [tag] directly at [cursor] (e.g. `<mm:ss.xx>` for word-by-word timing). */
fun insertInlineTag(text: String, cursor: Int, tag: String): Pair<String, Int> {
    val safeCursor = cursor.coerceIn(0, text.length)
    val updated = text.substring(0, safeCursor) + tag + text.substring(safeCursor)
    return updated to (safeCursor + tag.length)
}

/** Inserts an empty timestamped break line `[mm:ss.xx]` after the line containing [cursor]. */
fun insertInstrumentalBreak(text: String, cursor: Int, timeMs: Long): Pair<String, Int> {
    val safeCursor = cursor.coerceIn(0, text.length)
    val lineEnd = text.indexOf('\n', safeCursor).let { if (it < 0) text.length else it }
    val stamp = formatLrcTimestamp(timeMs)
    val insert = if (text.isEmpty()) stamp else "\n$stamp"
    val updated = text.substring(0, lineEnd) + insert + text.substring(lineEnd)
    return updated to (lineEnd + insert.length)
}

/**
 * Splits raw lyrics into line blocks suitable for tap-to-time synchronization.
 * Preserves existing line timestamps and `{shout}` / `{bg}` / `{agent:...}` markers.
 */
fun parseTimingBlocks(raw: String): List<TimingBlock> {
    if (raw.isBlank()) return emptyList()
    val blocks = mutableListOf<TimingBlock>()
    for (line in raw.lines()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || ANY_META_LINE.matches(trimmed)) continue
        if (trimmed.startsWith("<") && trimmed.endsWith(">")) {
            val last = blocks.lastOrNull()
            if (last != null && !last.isBreak && last.wordLine == null) blocks[blocks.lastIndex] = last.copy(wordLine = trimmed)
            continue
        }
        val match = LEADING_LRC_TIME.find(trimmed)
        if (match != null) {
            val min = match.groupValues[1].toLongOrNull() ?: 0L
            val sec = match.groupValues[2].toLongOrNull() ?: 0L
            val fracStr = match.groupValues[3]
            val frac = fracStr.toLongOrNull() ?: 0L
            val millis = if (fracStr.length == 3) frac else frac * 10L
            val timeMs = min * 60_000L + sec * 1000L + millis
            val content = trimmed.substring(match.range.last + 1).trim()
            blocks += if (content.replace(ANY_WORD_TIME, "").isBlank()) {
                TimingBlock(text = "", timeMs = timeMs, isBreak = true)
            } else {
                TimingBlock(text = content, timeMs = timeMs, isBreak = false)
            }
        } else {
            val content = trimmed.replace(ANY_WORD_TIME, "").trim()
            if (content.isNotEmpty()) blocks += TimingBlock(text = content, timeMs = null, isBreak = false)
        }
    }
    return blocks
}

/** The `[ar:]`-style metadata lines that [parseTimingBlocks] leaves out, so an editor can write them back. */
fun lyricsHeaderLines(raw: String): List<String> = raw.lines().map { it.trim() }.filter { ANY_META_LINE.matches(it) }

/**
 * Serializes [blocks] back into LRC text (or plain text if no block has a timestamp), after [header].
 * Word timings move with a re-stamped line and are dropped from a line whose time was cleared.
 */
fun serializeTimingBlocks(blocks: List<TimingBlock>, header: List<String> = emptyList()): String {
    return (header + blocks.flatMap { block ->
        when {
            block.isBreak && block.timeMs != null -> listOf(formatLrcTimestamp(block.timeMs))
            block.isBreak -> emptyList()
            block.timeMs != null -> {
                val shift = block.timeMs - (block.originalTimeMs ?: block.timeMs)
                val text = if (shift == 0L) block.text else ANY_WORD_TIME_CAPTURE.replace(block.text) {
                    val (m, sec, frac) = it.destructured
                    val ms = m.toLong() * 60_000L + sec.toLong() * 1000L + if (frac.length == 3) frac.toLong() else frac.toLong() * 10L
                    formatWordTimestamp(ms + shift)
                }
                listOfNotNull("${formatLrcTimestamp(block.timeMs)}$text", block.wordLine?.let { shiftWordLine(it, shift) })
            }
            else -> listOf(block.text.replace(ANY_WORD_TIME, "").trim())
        }
    }).joinToString("\n")
}

/** Whether [edited] differs from [original] once both go through the editor's own parse and serialize. */
fun lyricsEdited(original: String, edited: String): Boolean {
    fun normal(raw: String) = serializeTimingBlocks(parseTimingBlocks(raw), lyricsHeaderLines(raw))
    return edited != original && normal(edited) != normal(original)
}

/**
 * Extracts lyrics from fetched web content: raw `.lrc`/`.txt`, LRCLIB JSON, Genius HTML,
 * AZLyrics HTML, JSON-LD lyrics, or common HTML lyrics containers.
 * Returns null if no lyrics could be confidently extracted.
 */
fun extractLyricsFromWebContent(
    url: String,
    body: String,
    contentType: String? = null,
): String? {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return null

    // 1. LRCLIB / JSON responses with syncedLyrics or plainLyrics (check before raw LRC since JSON may contain [mm:ss.xx])
    val lowerUrl = url.lowercase(Locale.US)
    val lowerType = contentType?.lowercase(Locale.US).orEmpty()
    if (trimmed.startsWith("{") || lowerType.contains("json")) {
        extractJsonStringField(trimmed, "syncedLyrics")?.let { return normalizeExtractedText(it) }
        extractJsonStringField(trimmed, "plainLyrics")?.let { return normalizeExtractedText(it) }
        extractJsonStringField(trimmed, "lyrics")?.let { return normalizeExtractedText(it) }
    }

    // 2. Raw LRC / plain text files
    val looksHtml = trimmed.startsWith("<!doctype", ignoreCase = true) ||
        trimmed.startsWith("<html", ignoreCase = true) ||
        trimmed.contains("<body", ignoreCase = true)
    if (!looksHtml && (lowerType.startsWith("text/plain") || lowerUrl.endsWith(".lrc") || lowerUrl.endsWith(".txt") || ANY_LRC_TIME.containsMatchIn(trimmed.take(512)))) {
        return normalizeExtractedText(trimmed)
    }

    // 3. Genius: <div data-lyrics-container="true" ...>...</div>
    val geniusBlocks = extractGeniusContainers(body)
    if (geniusBlocks.isNotEmpty()) {
        val joined = geniusBlocks.joinToString("\n\n") { htmlFragmentToPlainText(it) }
        normalizeExtractedText(joined)?.let { return it }
    }

    // 4. AZLyrics: content right after the famous usage comment
    val azMatch = Regex(
        """<!--\s*Usage of azlyrics\.com content.*?-->([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE,
    ).find(body)
    if (azMatch != null) {
        normalizeExtractedText(htmlFragmentToPlainText(azMatch.groupValues[1]))?.let { return it }
    }

    // 5. JSON-LD <script type="application/ld+json"> with "lyrics" / "text"
    val jsonLdMatches = Regex(
        """<script[^>]*type=["']application/ld\+json["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE,
    ).findAll(body)
    for (m in jsonLdMatches) {
        val json = m.groupValues[1]
        if (json.contains("\"lyrics\"", ignoreCase = true)) {
            val sub = json.substringAfter("\"lyrics\"")
            extractJsonStringField(sub, "text")?.let { normalizeExtractedText(it)?.let { res -> return res } }
        }
    }

    // 6. Generic lyrics containers (div/section/pre/p with lyrics class or id)
    val genericMatches = extractGenericLyricsContainers(body)
    if (genericMatches.isNotEmpty()) {
        val best = genericMatches
            .mapNotNull { normalizeExtractedText(htmlFragmentToPlainText(it)) }
            .filter { it.lines().size >= 4 && it.length >= 60 }
            .maxByOrNull { it.length }
        if (best != null) return best
    }

    return null
}

private fun extractGeniusContainers(html: String): List<String> {
    val opener = Regex("""<div\b[^>]*data-lyrics-container\s*=\s*["']true["'][^>]*>""", RegexOption.IGNORE_CASE)
    val results = mutableListOf<String>()
    for (match in opener.findAll(html)) {
        val inner = extractBalancedTagInner(html, match.range.last + 1, "div") ?: continue
        // Remove Genius's embedded "Contributors / Translations / Lyrics" header div if nested inside container
        val cleaned = removeNestedDivsMatching(inner, Regex("""LyricsHeader|Contributors|Translations""", RegexOption.IGNORE_CASE))
        results.add(cleaned)
    }
    return results
}

private fun extractGenericLyricsContainers(html: String): List<String> {
    val opener = Regex(
        """<(div|section|pre|article)\b[^>]*(?:class|id)\s*=\s*["'][^"']*(?:lyric[-_]?body|lyrics[-_]?content|song[-_]?lyrics|lyrics[-_]?text|lyrics__container|\blyrics\b)[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE,
    )
    val results = mutableListOf<String>()
    for (match in opener.findAll(html)) {
        val tagName = match.groupValues[1].lowercase(Locale.US)
        val inner = extractBalancedTagInner(html, match.range.last + 1, tagName) ?: continue
        results.add(inner)
    }
    return results
}

private fun extractBalancedTagInner(html: String, contentStart: Int, tagName: String): String? {
    val token = Regex("""<(/?)$tagName\b[^>]*>""", RegexOption.IGNORE_CASE)
    var depth = 1
    for (m in token.findAll(html, contentStart)) {
        val isClosing = m.groupValues[1] == "/"
        val isSelfClosing = !isClosing && m.value.endsWith("/>")
        if (isSelfClosing) continue
        if (isClosing) {
            depth--
            if (depth == 0) {
                return html.substring(contentStart, m.range.first)
            }
        } else {
            depth++
        }
    }
    return null
}

private fun removeNestedDivsMatching(html: String, pattern: Regex): String {
    var current = html
    val opener = Regex("""<div\b[^>]*>""", RegexOption.IGNORE_CASE)
    var searchFrom = 0
    while (searchFrom < current.length) {
        val match = opener.find(current, searchFrom) ?: break
        if (pattern.containsMatchIn(match.value)) {
            val inner = extractBalancedTagInner(current, match.range.last + 1, "div")
            if (inner != null) {
                val endIdx = match.range.last + 1 + inner.length + "</div>".length
                if (endIdx <= current.length) {
                    current = current.removeRange(match.range.first, endIdx)
                    continue
                }
            }
        }
        searchFrom = match.range.last + 1
    }
    return current
}

private fun htmlFragmentToPlainText(fragment: String): String {
    var text = fragment
        .replace(Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""<button\b[^>]*>[\s\S]*?</button>""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""</(p|div|li|h[1-6]|tr)>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""<[^>]+>"""), "")
    text = decodeBasicHtmlEntities(text)
    return text
}

private fun decodeBasicHtmlEntities(text: String): String {
    if (!text.contains('&')) return text
    return text.replace(Regex("""&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);""")) { m ->
        val body = m.groupValues[1]
        when {
            body == "amp" -> "&"
            body == "lt" -> "<"
            body == "gt" -> ">"
            body == "quot" -> "\""
            body == "apos" || body == "#39" || body == "#x27" -> "'"
            body == "nbsp" -> " "
            body == "mdash" -> "—"
            body == "ndash" -> "–"
            body == "hellip" -> "…"
            body.startsWith("#x", ignoreCase = true) ->
                body.substring(2).toIntOrNull(16)?.let { cp ->
                    if (Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
                } ?: m.value
            body.startsWith("#") ->
                body.substring(1).toIntOrNull()?.let { cp ->
                    if (Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
                } ?: m.value
            else -> m.value
        }
    }
}

private fun extractJsonStringField(json: String, field: String): String? {
    val keyMatch = Regex(""""${Regex.escape(field)}"\s*:\s*"""").find(json) ?: return null
    val sb = StringBuilder()
    var i = keyMatch.range.last + 1
    while (i < json.length) {
        val c = json[i]
        if (c == '"') {
            return sb.toString().takeIf { it.isNotBlank() }
        }
        if (c == '\\' && i + 1 < json.length) {
            when (val next = json[i + 1]) {
                'n' -> { sb.append('\n'); i += 2 }
                'r' -> { i += 2 }
                't' -> { sb.append('\t'); i += 2 }
                '"' -> { sb.append('"'); i += 2 }
                '\\' -> { sb.append('\\'); i += 2 }
                '/' -> { sb.append('/'); i += 2 }
                'u' -> {
                    if (i + 5 < json.length) {
                        val hex = json.substring(i + 2, i + 6).toIntOrNull(16)
                        if (hex != null) sb.append(hex.toChar())
                        i += 6
                    } else {
                        i += 2
                    }
                }
                else -> { sb.append(next); i += 2 }
            }
        } else {
            sb.append(c)
            i++
        }
    }
    return null
}

private fun normalizeExtractedText(raw: String): String? {
    val lines = raw.replace("\r\n", "\n").replace("\r", "\n").lines()
        .map { it.trimEnd() }
    val collapsed = mutableListOf<String>()
    var blankRun = 0
    for (line in lines) {
        if (line.isBlank()) {
            blankRun++
            if (blankRun <= 1 && collapsed.isNotEmpty()) {
                collapsed.add("")
            }
        } else {
            blankRun = 0
            collapsed.add(line.trimStart())
        }
    }
    while (collapsed.isNotEmpty() && collapsed.last().isBlank()) {
        collapsed.removeAt(collapsed.lastIndex)
    }
    val result = collapsed.joinToString("\n").trim()
    return result.takeIf { it.isNotBlank() }
}
