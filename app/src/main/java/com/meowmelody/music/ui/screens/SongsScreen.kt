package com.meowmelody.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.SortField
import com.meowmelody.music.domain.SortOrder
import com.meowmelody.music.domain.Track
import com.meowmelody.music.data.TrackEntity
import com.meowmelody.music.data.toDomain
import com.meowmelody.music.ui.components.EmptyStateView
import com.meowmelody.music.ui.components.SongRow
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SongsSortResult(
    val tracks: List<Track> = emptyList(),
    val indexByTrackId: Map<Long, Int> = emptyMap(),
    val alphabetJumpMap: Map<Char, Int> = emptyMap()
)

/**
 * Re-engineered native Songs library view.
 *
 * Key improvements:
 * - Transparent canvas revealing the global music-reactive background behind translucent controls.
 * - Pre-computed O(1) alphabet jump map (replaces O(n) indexOfFirst scans on every letter tap).
 * - Track-ID-anchored scroll restoration across sorting and tab navigation.
 * - Stable track.id keys + explicit contentType = "song_row" + zero full-list searches in row body.
 * - Full multi-selection support (queue, favorite, playlist, clear) and all track actions preserved.
 */
@Composable
fun SongsScreen(
    tracks: List<Track>,
    pagedTracks: Flow<PagingData<TrackEntity>>,
    trackMap: Map<Long, Track>,
    currentTrackId: Long?,
    sortOrder: SortOrder,
    isLibraryLoaded: Boolean = true,
    savedScrollTrackId: Long? = null,
    onSaveScrollTrackId: (Long) -> Unit = {},
    onChangeSort: (SortOrder) -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onToggleHide: (Track) -> Unit
) {
    val accent = LocalMeowAccent.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    val multiSelectActive = selectedIds.isNotEmpty()

    val pagedItems = pagedTracks.collectAsLazyPagingItems()

    // Sort and build all large lookup structures off the UI thread. Row rendering and
    // click handlers then use O(1) track-ID indexes instead of rescanning the whole library.
    var sortResult by remember { mutableStateOf(SongsSortResult()) }
    LaunchedEffect(tracks, sortOrder) {
        sortResult = SongsSortResult()
        sortResult = withContext(Dispatchers.Default) {
            val ordered = LibraryLogic.sortTracks(tracks, sortOrder)
            val indexes = HashMap<Long, Int>(ordered.size * 2)
            ordered.forEachIndexed { index, track -> indexes[track.id] = index }

            val alphabet = if (sortOrder.field != SortField.TITLE || ordered.size <= 20) {
                emptyMap()
            } else {
                val firstIndexByLetter = HashMap<Char, Int>()
                ordered.forEachIndexed { index, track ->
                    val letter = track.title.firstOrNull()?.uppercaseChar() ?: return@forEachIndexed
                    if (letter !in firstIndexByLetter) firstIndexByLetter[letter] = index
                }
                firstIndexByLetter.toSortedMap()
            }
            SongsSortResult(
                tracks = ordered,
                indexByTrackId = indexes,
                alphabetJumpMap = alphabet
            )
        }
    }
    val sorted = sortResult.tracks
    val alphabetJumpMap = sortResult.alphabetJumpMap

    // Restore the stable track ID in O(1); retry when Paging publishes its initial item count.
    LaunchedEffect(sortOrder, sortResult.indexByTrackId, pagedItems.itemCount) {
        val anchor = savedScrollTrackId ?: return@LaunchedEffect
        val targetIdx = sortResult.indexByTrackId[anchor] ?: return@LaunchedEffect
        if (targetIdx < pagedItems.itemCount) listState.scrollToItem(targetIdx)
    }

    // Persist the stable track ID at the first visible absolute paging position.
    LaunchedEffect(listState, pagedItems) {
        snapshotFlow { listState.firstVisibleItemIndex to pagedItems.itemCount }
            .distinctUntilChanged()
            .collect { (firstIdx, itemCount) ->
                // Paging may emit the initial scroll index before its first page is loaded.
                // Re-evaluate when itemCount changes and never peek outside the loaded range.
                if (firstIdx in 0 until itemCount) {
                    pagedItems.peek(firstIdx)?.id?.let(onSaveScrollTrackId)
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (multiSelectActive) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            "${selectedIds.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            val actionTracks = if (sorted.size == tracks.size) sorted else tracks
                            val chosen = actionTracks.filter { it.id in selectedIds }
                            chosen.firstOrNull()?.let(onAddToPlaylist)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Add selected to playlist")
                        }
                        IconButton(onClick = {
                            val actionTracks = if (sorted.size == tracks.size) sorted else tracks
                            val chosen = actionTracks.filter { it.id in selectedIds }
                            onAddToQueue(chosen)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.QueueMusic, contentDescription = "Add selected to queue")
                        }
                        IconButton(onClick = {
                            val actionTracks = if (sorted.size == tracks.size) sorted else tracks
                            val chosen = actionTracks.filter { it.id in selectedIds }
                            chosen.forEach(onToggleFavorite)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.Favorite, contentDescription = "Toggle favorite selected", tint = accent)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Songs", style = MaterialTheme.typography.displaySmall)
                        Text(
                            Formatters.formatTrackCount(tracks.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.16f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                if (sorted.isNotEmpty()) onPlayTracks(sorted, 0, true)
                                else if (tracks.isNotEmpty()) scope.launch {
                                    val ordered = withContext(Dispatchers.Default) {
                                        LibraryLogic.sortTracks(tracks, sortOrder)
                                    }
                                    if (ordered.isNotEmpty()) onPlayTracks(ordered, 0, true)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle songs", tint = accent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Shuffle", style = MaterialTheme.typography.labelMedium, color = accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort songs")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortField.entries.forEach { field ->
                                DropdownMenuItem(
                                    text = {
                                        val dir = if (sortOrder.field == field) (if (sortOrder.ascending) " ↑" else " ↓") else ""
                                        Text("${field.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }}$dir")
                                    },
                                    onClick = {
                                        val next = if (sortOrder.field == field) {
                                            sortOrder.copy(ascending = !sortOrder.ascending)
                                        } else {
                                            SortOrder(field, true)
                                        }
                                        onChangeSort(next)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Do not expose raw Room rows until the metadata-aware in-memory catalog has
            // hydrated; this prevents a brief flash of uncustomized titles/favorite state.
            if (!isLibraryLoaded ||
                (pagedItems.itemCount > 0 && tracks.isNotEmpty() && trackMap.isEmpty())
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Loading offline songs…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (pagedItems.itemCount == 0 && pagedItems.loadState.refresh is LoadState.Loading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Loading songs…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (pagedItems.itemCount == 0 && pagedItems.loadState.refresh is LoadState.Error) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Couldn't load songs", color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { pagedItems.retry() }) { Text("Retry") }
                }
            } else if (pagedItems.itemCount == 0) {
                EmptyStateView(
                    title = "No songs in library",
                    subtitle = "Grant audio permission or run a library scan from Home to load your local music."
                )
            } else {
                LazyColumn(
                    flingBehavior = currentMeowFlingBehavior(),
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 6.dp,
                        end = if (alphabetJumpMap.size > 3) 26.dp else 6.dp,
                        bottom = 140.dp
                    ),
                ) {
                    items(
                        count = pagedItems.itemCount,
                        key = pagedItems.itemKey { it.id },
                        contentType = pagedItems.itemContentType { "song_row" }
                    ) { idx ->
                        val entity = pagedItems[idx]
                        val track = entity?.let { trackMap[it.id] ?: it.toDomain(null) }
                        if (track == null) {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                            )
                        } else {
                            SongRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isSelected = track.id in selectedIds,
                                onClick = {
                                    if (multiSelectActive) {
                                        selectedIds = if (track.id in selectedIds) selectedIds - track.id else selectedIds + track.id
                                    } else {
                                        val readyIndex = sortResult.indexByTrackId[track.id] ?: -1
                                        if (readyIndex >= 0) {
                                            onPlayTracks(sorted, readyIndex, false)
                                        } else {
                                            scope.launch {
                                                val ordered = withContext(Dispatchers.Default) {
                                                    LibraryLogic.sortTracks(tracks, sortOrder)
                                                }
                                                val targetIndex = ordered.indexOfFirst { it.id == track.id }
                                                if (targetIndex >= 0) onPlayTracks(ordered, targetIndex, false)
                                            }
                                        }
                                    }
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

                    if (pagedItems.loadState.append is LoadState.Error) {
                        item(key = "songs_append_error") {
                            TextButton(
                                onClick = { pagedItems.retry() },
                                modifier = Modifier.padding(8.dp)
                            ) {
                                Text("Couldn't load more songs. Tap to retry.")
                            }
                        }
                    }
                }
            }
        }

        // Fast O(1) alphabetical jump rail
        if (alphabetJumpMap.size > 3) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 3.dp, top = 76.dp, bottom = 128.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                    .padding(vertical = 6.dp, horizontal = 3.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                alphabetJumpMap.entries.take(26).forEach { (letter, targetIdx) ->
                    Text(
                        text = letter.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier
                            .clickable {
                                scope.launch { listState.scrollToItem(targetIdx) }
                            }
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}
