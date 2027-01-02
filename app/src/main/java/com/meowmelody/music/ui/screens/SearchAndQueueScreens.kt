package com.meowmelody.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.meowmelody.music.domain.SearchResults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmelody.music.ai.SearchFilterChip
import com.meowmelody.music.ai.SmartLocalSearchParser
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.Album
import com.meowmelody.music.domain.Artist
import com.meowmelody.music.domain.FolderNode
import com.meowmelody.music.domain.GenreGroup
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.NamedQueue
import com.meowmelody.music.domain.Playlist
import com.meowmelody.music.domain.Track
import com.meowmelody.music.ui.components.ArtworkImage
import com.meowmelody.music.ui.components.EmptyStateView
import com.meowmelody.music.ui.components.SongRow
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

@Composable
fun SearchScreen(
    tracks: List<Track>,
    albums: List<Album>,
    artists: List<Artist>,
    genres: List<GenreGroup>,
    folders: List<FolderNode>,
    playlists: List<Playlist>,
    recentSearches: List<String>,
    currentTrackId: Long?,
    onRecordSearch: (String) -> Unit,
    onClearHistory: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    searchIndex: LibraryLogic.SearchIndex? = null,
    onPlayNext: (Track) -> Unit = { track -> onAddToQueue(listOf(track)) },
    onToggleHide: (Track) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(SearchResults()) }
    var smartChips by remember { mutableStateOf<List<SearchFilterChip>>(emptyList()) }
    val accent = LocalMeowAccent.current
    val exampleSmartQueries = remember {
        listOf("favorites under 3m", "unplayed tracks", "recently added", "chill songs")
    }

    LaunchedEffect(query, searchIndex, playlists, tracks) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            results = SearchResults()
            smartChips = emptyList()
            return@LaunchedEffect
        }
        delay(90L)
        val (computedResults, detectedChips) = withContext(Dispatchers.Default) {
            val smartEval = SmartLocalSearchParser.evaluate(trimmed, tracks)
            smartEval.parsed.chips.let { chips ->
                if (smartEval.usedSmartFilters) {
                    val baseNonSong = if (smartEval.parsed.keywords.isNotEmpty()) {
                        val kw = smartEval.parsed.keywords.joinToString(" ")
                        searchIndex?.search(kw, playlists)
                            ?: LibraryLogic.searchLibrary(kw, tracks, albums, artists, genres, folders, playlists)
                    } else {
                        SearchResults(query = trimmed)
                    }
                    baseNonSong.copy(query = trimmed, songs = smartEval.matchedTracks) to chips
                } else {
                    val classic = if (searchIndex != null) {
                        searchIndex.search(trimmed, playlists)
                    } else {
                        LibraryLogic.searchLibrary(trimmed, tracks, albums, artists, genres, folders, playlists)
                    }
                    classic to chips
                }
            }
        }
        results = computedResults
        smartChips = detectedChips
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Try \"favorites under 3m\" or search songs…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )

        if (smartChips.isNotEmpty() && query.isNotBlank()) {
            LazyRow(
                flingBehavior = currentMeowFlingBehavior(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(smartChips, key = { it.label }) { chip ->
                    FilterChip(
                        selected = true,
                        onClick = {},
                        label = { Text(chip.label) }
                    )
                }
            }
        }

        if (query.isBlank()) {
            LazyRow(
                flingBehavior = currentMeowFlingBehavior(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(exampleSmartQueries) { suggestion ->
                    FilterChip(
                        selected = false,
                        onClick = { query = suggestion },
                        label = { Text(suggestion) }
                    )
                }
            }
            if (recentSearches.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent Searches", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearHistory) { Text("Clear") }
                }
                LazyRow(
                    flingBehavior = currentMeowFlingBehavior(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recentSearches) { item ->
                        FilterChip(selected = false, onClick = { query = item }, label = { Text(item) })
                    }
                }
            } else {
                EmptyStateView("Smart Offline Search", "Matches titles, artists, genres, personal tags, and natural phrases like \"2010s rock\" or \"favorites under 3m\".")
            }
        } else if (results.isEmpty) {
            EmptyStateView("No results for \"$query\"", "Try a shorter keyword, different spelling, or simpler filter.")
        } else {
            LazyColumn(
                flingBehavior = currentMeowFlingBehavior(),contentPadding = PaddingValues(bottom = 180.dp)) {
                if (results.songs.isNotEmpty()) {
                    item {
                        Text("Songs (${results.songs.size})", style = MaterialTheme.typography.titleMedium, color = accent, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                    }
                    itemsIndexed(results.songs.take(40), key = { _, t -> "s_${t.id}" }, contentType = { _, _ -> "song_row" }) { idx, track ->
                        SongRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            onClick = {
                                onRecordSearch(query)
                                onPlayTracks(results.songs, idx, false)
                            },
                            onToggleFavorite = { onToggleFavorite(track) },
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(listOf(track)) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onEditMetadata = { onEditMetadata(track) },
                            onToggleHide = { onToggleHide(track) }
                        )
                    }
                }
                if (results.albums.isNotEmpty()) {
                    item { Text("Albums (${results.albums.size})", style = MaterialTheme.typography.titleMedium, color = accent, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) }
                    items(results.albums.take(10), key = { "a_${it.id}" }, contentType = { "album_search_row" }) { album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRecordSearch(query); onPlayTracks(album.tracks, 0, false) }
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkImage(album.artworkUri, album.title, modifier = Modifier.size(44.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(album.title, style = MaterialTheme.typography.titleMedium)
                                Text(album.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (results.artists.isNotEmpty()) {
                    item { Text("Artists (${results.artists.size})", style = MaterialTheme.typography.titleMedium, color = accent, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) }
                    items(results.artists.take(10), key = { "ar_${it.name}" }, contentType = { "artist_search_row" }) { artist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRecordSearch(query); onPlayTracks(artist.tracks, 0, false) }
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(artist.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text("${artist.trackCount} songs", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QueueScreen(
    queue: List<Track>,
    currentIndex: Int,
    savedQueues: List<NamedQueue>,
    onPlayAtIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSaveQueueSnapshot: (String) -> Unit,
    onSaveQueueAsPlaylist: (String) -> Unit,
    onSwitchSavedQueue: (NamedQueue) -> Unit,
    onDeleteSavedQueue: (String) -> Unit
) {
    val accent = LocalMeowAccent.current
    var showSavePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showSaveQueueDialog by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Queue", style = MaterialTheme.typography.displaySmall)
                Text("${queue.size} tracks up next", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (queue.isNotEmpty()) {
                IconButton(onClick = { showSaveQueueDialog = true }) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save queue snapshot")
                }
                IconButton(onClick = { showSavePlaylistDialog = true }) {
                    Icon(Icons.Rounded.Save, contentDescription = "Save queue as playlist")
                }
                IconButton(onClick = onClearQueue) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear queue")
                }
            }
        }

        if (savedQueues.isNotEmpty()) {
            LazyRow(
                flingBehavior = currentMeowFlingBehavior(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(savedQueues, key = { it.id }) { sq ->
                    FilterChip(
                        selected = false,
                        onClick = { onSwitchSavedQueue(sq) },
                        label = { Text("${sq.name} (${sq.trackIds.size})") },
                        trailingIcon = if (sq.id != "default_queue") {
                            {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Delete saved queue",
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeleteSavedQueue(sq.id) }
                                )
                            }
                        } else null
                    )
                }
            }
        }

        if (queue.isEmpty()) {
            EmptyStateView("Queue is empty", "Play any song, album, folder, or playlist to build your active queue.")
        } else {
            LazyColumn(
                flingBehavior = currentMeowFlingBehavior(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(queue, key = { idx, t -> "${idx}_${t.id}" }, contentType = { _, _ -> "queue_row" }) { idx, track ->
                    val isCurrent = idx == currentIndex
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isCurrent) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onPlayAtIndex(idx) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkImage(track.artworkUri, track.title, modifier = Modifier.size(42.dp), cornerRadius = 10.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    color = if (isCurrent) accent else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            IconButton(enabled = idx > 0, onClick = { onMoveItem(idx, idx - 1) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                            }
                            IconButton(enabled = idx < queue.lastIndex, onClick = { onMoveItem(idx, idx + 1) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onRemoveAt(idx) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "Remove from queue", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(170.dp)) }
            }
        }
    }

    if (showSaveQueueDialog) {
        var name by rememberSaveable { mutableStateOf("Saved Queue") }
        AlertDialog(
            onDismissRequest = { showSaveQueueDialog = false },
            title = { Text("Save Queue Snapshot") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Saves current tracks, position, shuffle, and repeat mode so you can resume later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Queue name") })
                }
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = { onSaveQueueSnapshot(name.trim()); showSaveQueueDialog = false }) { Text("Save Queue") }
            },
            dismissButton = { TextButton(onClick = { showSaveQueueDialog = false }) { Text("Cancel") } }
        )
    }

    if (showSavePlaylistDialog) {
        var name by rememberSaveable { mutableStateOf("My Playlist") }
        AlertDialog(
            onDismissRequest = { showSavePlaylistDialog = false },
            title = { Text("Save Queue as Playlist") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Playlist name") })
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = { onSaveQueueAsPlaylist(name.trim()); showSavePlaylistDialog = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSavePlaylistDialog = false }) { Text("Cancel") } }
        )
    }
}
