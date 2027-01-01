package com.meowmelody.music.domain

import java.util.Locale

object LibraryLogic {

    fun sortTracks(tracks: List<Track>, order: SortOrder): List<Track> {
        val comparator: Comparator<Track> = when (order.field) {
            // SQLite's built-in NOCASE collation folds ASCII A-Z only. Keep the in-memory
            // comparator identical so Paging positions, alphabet jumps and playback agree.
            SortField.TITLE -> compareBy(sqliteNoCaseComparator) { it.title }
            SortField.ARTIST -> compareBy(sqliteNoCaseComparator) { it.artist }
            SortField.ALBUM -> compareBy<Track, String>(sqliteNoCaseComparator) { it.album }
                .thenBy { it.discNumber }
                .thenBy { it.trackNumber }
            SortField.DURATION -> compareBy { it.durationMs }
            SortField.YEAR -> compareBy { it.year }
            SortField.DATE_ADDED -> compareBy { it.dateAddedSec }
            SortField.DATE_MODIFIED -> compareBy { it.dateModifiedSec }
            SortField.PLAY_COUNT -> compareBy { it.playCount }
            SortField.TRACK_NUMBER -> compareBy<Track> { it.discNumber }.thenBy { it.trackNumber }
            SortField.FILE_SIZE -> compareBy { it.sizeBytes }
        }
        val directedComparator = if (order.ascending) comparator else comparator.reversed()
        // SQL paging always uses track ID as the final ascending tie-breaker.
        return tracks.sortedWith(directedComparator.thenBy { it.id })
    }

    private val sqliteNoCaseComparator = Comparator<String> { left, right ->
        val sharedLength = minOf(left.length, right.length)
        for (index in 0 until sharedLength) {
            val leftChar = left[index].let { if (it in 'A'..'Z') (it.code + 32).toChar() else it }
            val rightChar = right[index].let { if (it in 'A'..'Z') (it.code + 32).toChar() else it }
            if (leftChar != rightChar) return@Comparator leftChar.compareTo(rightChar)
        }
        left.length.compareTo(right.length)
    }
    }

    fun groupAlbums(tracks: List<Track>): List<Album> {
        return tracks.groupBy { it.albumId }
            .map { (albumId, albumTracks) ->
                val ordered = albumTracks.sortedWith(compareBy<Track> { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title })
                val first = ordered.first()
                Album(
                    id = albumId,
                    title = first.album.ifBlank { "Unknown Album" },
                    artist = first.albumArtist.ifBlank { first.artist.ifBlank { "Unknown Artist" } },
                    year = ordered.maxOfOrNull { it.year } ?: 0,
                    trackCount = ordered.size,
                    totalDurationMs = ordered.sumOf { it.durationMs },
                    artworkUri = ordered.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                    tracks = ordered
                )
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    }

    fun groupArtists(tracks: List<Track>): List<Artist> {
        val map = linkedMapOf<String, MutableList<Track>>()
        for (track in tracks) {
            for (artistName in track.splitArtists) {
                map.getOrPut(artistName) { mutableListOf() }.add(track)
            }
        }
        return map.map { (name, artistTracks) ->
            val distinct = artistTracks.distinctBy { it.id }
            val albums = groupAlbums(distinct)
            Artist(
                name = name,
                albumCount = albums.size,
                trackCount = distinct.size,
                totalDurationMs = distinct.sumOf { it.durationMs },
                artworkUri = distinct.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                albums = albums,
                tracks = distinct.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    fun groupGenres(tracks: List<Track>): List<GenreGroup> {
        val map = linkedMapOf<String, MutableList<Track>>()
        for (track in tracks) {
            for (genreName in track.splitGenres) {
                map.getOrPut(genreName) { mutableListOf() }.add(track)
            }
        }
        return map.map { (name, genreTracks) ->
            val distinct = genreTracks.distinctBy { it.id }
            GenreGroup(
                name = name,
                trackCount = distinct.size,
                totalDurationMs = distinct.sumOf { it.durationMs },
                artworkUri = distinct.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                tracks = distinct.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    fun buildFolders(tracks: List<Track>): List<FolderNode> {
        val byPath = tracks.groupBy { it.folderPath.trimEnd('/').ifBlank { "/" } }
        val allPaths = byPath.keys.sorted()
        val childrenByParent = HashMap<String, MutableList<String>>(allPaths.size)
        for (path in allPaths) {
            if (path == "/") continue
            val parent = path.substringBeforeLast('/', "").ifBlank { null }
            if (parent != null) {
                childrenByParent.getOrPut(parent) { ArrayList(2) }.add(path)
            }
        }
        return allPaths.map { path ->
            val folderTracks = byPath[path].orEmpty().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            val name = path.substringAfterLast('/').ifBlank { "Root" }
            val parent = path.substringBeforeLast('/', "").ifBlank { null }
            val directChildren = childrenByParent[path].orEmpty()
            FolderNode(
                path = path,
                name = name,
                parentPath = parent,
                trackCount = folderTracks.size,
                totalDurationMs = folderTracks.sumOf { it.durationMs },
                artworkUri = folderTracks.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                tracks = folderTracks,
                childFolders = directChildren
            )
        }
    }

    /**
     * Pre-normalized library search index built once per structural library snapshot
     * so keystrokes scan pre-lowercased strings without allocating per-row copies.
     */
    class SearchIndex(
        tracks: List<Track>,
        albums: List<Album>,
        artists: List<Artist>,
        genres: List<GenreGroup>,
        folders: List<FolderNode>
    ) {
        private class IndexedItem<T>(val item: T, val haystack: String)

        private val trackEntries = tracks.map {
            IndexedItem(
                it,
                buildString(64) {
                    append(it.title.lowercase(Locale.ROOT)).append('\n')
                    append(it.artist.lowercase(Locale.ROOT)).append('\n')
                    append(it.album.lowercase(Locale.ROOT)).append('\n')
                    if (it.personalTags.isNotEmpty()) append(it.personalTags.lowercase(Locale.ROOT))
                }
            )
        }
        private val albumEntries = albums.map {
            IndexedItem(
                it,
                "${it.title.lowercase(Locale.ROOT)}\n${it.artist.lowercase(Locale.ROOT)}"
            )
        }
        private val artistEntries = artists.map { IndexedItem(it, it.name.lowercase(Locale.ROOT)) }
        private val genreEntries = genres.map { IndexedItem(it, it.name.lowercase(Locale.ROOT)) }
        private val folderEntries = folders.map {
            IndexedItem(
                it,
                "${it.name.lowercase(Locale.ROOT)}\n${it.path.lowercase(Locale.ROOT)}"
            )
        }

        fun search(query: String, playlists: List<Playlist>): SearchResults {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return SearchResults()
            val needle = trimmed.lowercase(Locale.ROOT)
            return SearchResults(
                query = trimmed,
                songs = trackEntries.filter { it.haystack.contains(needle) }.map { it.item },
                albums = albumEntries.filter { it.haystack.contains(needle) }.map { it.item },
                artists = artistEntries.filter { it.haystack.contains(needle) }.map { it.item },
                genres = genreEntries.filter { it.haystack.contains(needle) }.map { it.item },
                folders = folderEntries.filter { it.haystack.contains(needle) }.map { it.item },
                playlists = playlists.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
            )
        }
    }

    fun searchLibrary(
        query: String,
        tracks: List<Track>,
        albums: List<Album>,
        artists: List<Artist>,
        genres: List<GenreGroup>,
        folders: List<FolderNode>,
        playlists: List<Playlist>
    ): SearchResults {
        return SearchIndex(tracks, albums, artists, genres, folders).search(query, playlists)
    }

    fun findPotentialDuplicates(tracks: List<Track>): List<DuplicateGroup> {
        return tracks.groupBy { track ->
            val durationBucket = track.durationMs / 2000L
            "${track.title.trim().lowercase(Locale.ROOT)}|${track.artist.trim().lowercase(Locale.ROOT)}|$durationBucket"
        }.filterValues { it.size > 1 }
            .map { (sig, list) -> DuplicateGroup(signature = sig, tracks = list) }
    }

    fun computeSmartPlaylist(rule: SmartPlaylistRule, tracks: List<Track>, limit: Int = 50): List<Track> {
        return when (rule) {
            SmartPlaylistRule.RECENTLY_ADDED -> tracks.sortedByDescending { it.dateAddedSec }.take(limit)
            SmartPlaylistRule.RECENTLY_PLAYED -> tracks.filter { it.lastPlayedMs > 0L }.sortedByDescending { it.lastPlayedMs }.take(limit)
            SmartPlaylistRule.MOST_PLAYED -> tracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(limit)
            SmartPlaylistRule.FAVORITES -> tracks.filter { it.isFavorite }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            SmartPlaylistRule.NEVER_PLAYED -> tracks.filter { it.playCount == 0 }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            SmartPlaylistRule.RECENTLY_MODIFIED -> tracks.sortedByDescending { it.dateModifiedSec }.take(limit)
        }
    }

    private val lrcLineRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val wordTagRegex = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>\s*([^<]+)""")
    private val lrcOffsetRegex = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)

    private fun toMillis(min: String, sec: String, frac: String?): Long {
        val m = min.toLongOrNull() ?: 0L
        val s = sec.toLongOrNull() ?: 0L
        val ms = when (frac?.length ?: 0) {
            0 -> 0L
            1 -> (frac?.toLongOrNull() ?: 0L) * 100L
            2 -> (frac?.toLongOrNull() ?: 0L) * 10L
            else -> frac?.take(3)?.toLongOrNull() ?: 0L
        }
        return m * 60_000L + s * 1000L + ms
    }

    fun parseLyrics(trackId: Long, rawText: String, sourceLabel: String = "Local"): TrackLyrics {
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
        val offsetMs = lrcOffsetRegex.find(normalized)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val parsedLines = mutableListOf<LyricLine>()
        var hasTimestamps = false
        var hasWords = false

        for (rawLine in normalized.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.matches(Regex("""\[(ar|ti|al|au|by|length|offset|re|ve):.*]""", RegexOption.IGNORE_CASE))) {
                continue
            }

            val timeMatches = lrcLineRegex.findAll(trimmed).toList()
            if (timeMatches.isEmpty()) {
                parsedLines.add(LyricLine(text = trimmed, timestampMs = null))
                continue
            }

            hasTimestamps = true
            val contentStart = timeMatches.last().range.last + 1
            val content = trimmed.substring(contentStart).trim()

            val wordMatches = wordTagRegex.findAll(content).toList()
            val words = if (wordMatches.isNotEmpty()) {
                hasWords = true
                wordMatches.mapIndexed { idx, match ->
                    val start = toMillis(match.groupValues[1], match.groupValues[2], match.groupValues[3])
                    val nextStart = wordMatches.getOrNull(idx + 1)?.let {
                        toMillis(it.groupValues[1], it.groupValues[2], it.groupValues[3])
                    }
                    LyricWord(text = match.groupValues[4].trim(), startMs = start, endMs = nextStart)
                }
            } else {
                emptyList()
            }

            val plainLineText = if (words.isNotEmpty()) {
                words.joinToString(" ") { it.text }
            } else {
                content
            }

            for (tm in timeMatches) {
                val ts = toMillis(tm.groupValues[1], tm.groupValues[2], tm.groupValues[3])
                parsedLines.add(LyricLine(text = plainLineText, timestampMs = ts, words = words))
            }
        }

        val finalLines = if (hasTimestamps) {
            parsedLines.sortedBy { it.timestampMs ?: Long.MAX_VALUE }
        } else {
            parsedLines
        }

        return TrackLyrics(
            trackId = trackId,
            rawText = normalized,
            isSynced = hasTimestamps,
            hasWordTimestamps = hasWords,
            lines = finalLines,
            offsetMs = offsetMs,
            sourceLabel = sourceLabel
        )
    }

    fun findActiveLyricIndex(lyrics: TrackLyrics, positionMs: Long): Int {
        if (!lyrics.isSynced || lyrics.lines.isEmpty()) return -1
        val adjusted = positionMs + lyrics.offsetMs
        var active = -1
        for (i in lyrics.lines.indices) {
            val ts = lyrics.lines[i].timestampMs ?: continue
            if (ts <= adjusted) active = i else break
        }
        return active
    }

    fun exportM3u8(playlistName: String, tracks: List<Track>): String {
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        sb.appendLine("#PLAYLIST:$playlistName")
        for (track in tracks) {
            val sec = (track.durationMs / 1000L).coerceAtLeast(-1L)
            sb.appendLine("#EXTINF:$sec,${track.artist} - ${track.title}")
            sb.appendLine(track.contentUri.ifBlank { "${track.folderPath}/${track.fileName}" })
        }
        return sb.toString()
    }

    fun parseM3uEntries(content: String): List<String> {
        return content.replace("\r\n", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
    }
}
