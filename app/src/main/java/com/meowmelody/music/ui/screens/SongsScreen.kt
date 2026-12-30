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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.SortField
import com.meowmelody.music.domain.SortOrder
import com.meowmelody.music.domain.Track
import com.meowmelody.music.ui.components.EmptyStateView
import com.meowmelody.music.ui.components.SongRow
import kotlinx.coroutines.launch

@Composable
fun SongsScreen(
    tracks: List<Track>,
    currentTrackId: Long?,
    sortOrder: SortOrder,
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

    val sorted = remember(tracks, sortOrder) {
        LibraryLogic.sortTracks(tracks.filterNot { it.isHidden }, sortOrder)
    }

    val alphabet = remember(sorted) {
        sorted.mapNotNull { it.title.firstOrNull()?.uppercaseChar() }.distinct().sorted()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (multiSelectActive) {
                Surface(
                    color = accent.copy(alpha = 0.16f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                        }
                        Text("${selectedIds.size} selected", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val chosen = sorted.filter { it.id in selectedIds }
                            onAddToQueue(chosen)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.QueueMusic, contentDescription = "Add selected to queue")
                        }
                        IconButton(onClick = {
                            val chosen = sorted.filter { it.id in selectedIds }
                            chosen.forEach(onToggleFavorite)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.Favorite, contentDescription = "Toggle favorite selected")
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
                            Formatters.formatTrackCount(sorted.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { if (sorted.isNotEmpty()) onPlayTracks(sorted, 0, true) }) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle songs", tint = accent)
                    }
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

            if (sorted.isEmpty()) {
                EmptyStateView(
                    title = "No songs in library",
                    subtitle = "Grant audio permission or rescan from Home to load your local music."
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 6.dp, end = 22.dp, bottom = 180.dp)
                ) {
                    itemsIndexed(sorted, key = { _, track -> track.id }, contentType = { _, _ -> "song_row" }) { idx, track ->
                        SongRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isSelected = track.id in selectedIds,
                            onClick = {
                                if (multiSelectActive) {
                                    selectedIds = if (track.id in selectedIds) selectedIds - track.id else selectedIds + track.id
                                } else {
                                    onPlayTracks(sorted, idx, false)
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
            }
        }

        // Fast alphabetical scroll rail
        if (sorted.size > 20 && sortOrder.field == SortField.TITLE && alphabet.size > 3) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp, top = 72.dp, bottom = 160.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                    .padding(vertical = 6.dp, horizontal = 3.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                alphabet.take(26).forEach { letter ->
                    Text(
                        text = letter.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier
                            .clickable {
                                val target = sorted.indexOfFirst {
                                    it.title.firstOrNull()?.uppercaseChar() == letter
                                }
                                if (target >= 0) scope.launch { listState.scrollToItem(target) }
                            }
                            .padding(horizontal = 3.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}
