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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.IconCatalog
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.LibraryLogic
import com.meowmelody.music.domain.NavConfig
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.Playlist
import com.meowmelody.music.domain.SmartPlaylistRule
import com.meowmelody.music.domain.Track
import com.meowmelody.music.ui.components.EmptyStateView
import com.meowmelody.music.ui.components.SongRow
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

@Composable
fun PlaylistsScreen(
    tracks: List<Track>,
    trackMap: Map<Long, Track>,
    playlists: List<Playlist>,
    currentTrackId: Long?,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onExportPlaylist: (Playlist, List<Track>) -> Unit,
    onImportPlaylist: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = { track -> onAddToQueue(listOf(track)) },
    onToggleHide: (Track) -> Unit = {}
) {
    val accent = LocalMeowAccent.current
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var selectedPlaylistKey by rememberSaveable { mutableStateOf<String?>(null) }
    val activeDetail = remember(selectedPlaylistKey, playlists, tracks, trackMap) {
        when (val key = selectedPlaylistKey) {
            null -> null
            else -> when {
                key.startsWith("smart:") -> {
                    val ruleName = key.removePrefix("smart:")
                    SmartPlaylistRule.entries.firstOrNull { it.name == ruleName }?.let { rule ->
                        val label = rule.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                        label to LibraryLogic.computeSmartPlaylist(rule, tracks)
                    }
                }
                key.startsWith("playlist:") -> {
                    val playlistId = key.removePrefix("playlist:").toLongOrNull()
                    playlists.firstOrNull { it.id == playlistId }?.let { playlist ->
                        playlist.name to playlist.trackIds.mapNotNull { trackMap[it] }
                    }
                }
                else -> null
            }
        }
    }
    if (activeDetail != null) {
        CollectionDetailView(
            title = activeDetail.first,
            subtitle = Formatters.formatTrackCount(activeDetail.second.size),
            artworkUri = activeDetail.second.firstOrNull()?.artworkUri,
            tracks = activeDetail.second,
            currentTrackId = currentTrackId,
            onBack = { selectedPlaylistKey = null },
            onPlayTracks = onPlayTracks,
            onToggleFavorite = onToggleFavorite,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onEditMetadata = onEditMetadata,
            onPlayNext = onPlayNext,
            onToggleHide = onToggleHide
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Playlists", style = MaterialTheme.typography.displaySmall, modifier = Modifier.weight(1f))
            IconButton(onClick = onImportPlaylist) {
                Icon(Icons.Rounded.FileUpload, contentDescription = "Import M3U/M3U8 playlist")
            }
            IconButton(onClick = { showCreate = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Create playlist", tint = accent)
            }
        }

        LazyColumn(

            flingBehavior = currentMeowFlingBehavior(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 180.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Smart Playlists", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(SmartPlaylistRule.entries) { rule ->
                        val label = rule.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                        val itemsList = LibraryLogic.computeSmartPlaylist(rule, tracks)
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { selectedPlaylistKey = "smart:${rule.name}" }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                                Text(label, fontWeight = FontWeight.SemiBold)
                                Text(Formatters.formatTrackCount(itemsList.size), color = accent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text("Your Playlists", style = MaterialTheme.typography.titleMedium)
            }

            if (playlists.isEmpty()) {
                item {
                    EmptyStateView(
                        title = "No custom playlists yet",
                        subtitle = "Create a playlist or import an M3U/M3U8 file.",
                        actionLabel = "Create Playlist",
                        onAction = { showCreate = true }
                    )
                }
            } else {
                items(playlists, key = { it.id }, contentType = { "playlist_row" }) { pl ->
                    val plTracks = pl.trackIds.mapNotNull { trackMap[it] }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { selectedPlaylistKey = "playlist:${pl.id}" }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.QueueMusic, contentDescription = null, tint = accent, modifier = Modifier.size(30.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    Formatters.formatTrackCount(plTracks.size),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { if (plTracks.isNotEmpty()) onPlayTracks(plTracks, 0, false) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play playlist")
                            }
                            IconButton(onClick = { onExportPlaylist(pl, plTracks) }) {
                                Icon(Icons.Rounded.FileDownload, contentDescription = "Export M3U8")
                            }
                            IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete playlist")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Create Playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onCreatePlaylist(name.trim())
                        showCreate = false
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun FavoritesScreen(
    tracks: List<Track>,
    currentTrackId: Long?,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = { track -> onAddToQueue(listOf(track)) },
    onToggleHide: (Track) -> Unit = {}
) {
    val accent = LocalMeowAccent.current
    val favs = tracks
    Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Favorites", style = MaterialTheme.typography.displaySmall)
                Text(Formatters.formatTrackCount(favs.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (favs.isNotEmpty()) {
                IconButton(onClick = { onPlayTracks(favs, 0, true) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle favorites", tint = accent)
                }
            }
        }
        if (favs.isEmpty()) {
            EmptyStateView("No favorites yet", "Tap the heart on any song to save it here.")
        } else {
            LazyColumn(
                flingBehavior = currentMeowFlingBehavior(),contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 180.dp)) {
                itemsIndexed(favs, key = { _, track -> track.id }, contentType = { _, _ -> "song_row" }) { idx, track ->
                    SongRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        onClick = { onPlayTracks(favs, idx, false) },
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
}

@Composable
fun MoreDirectoryScreen(
    navConfig: NavConfig,
    onSelectDestination: (NavDestinationId) -> Unit,
    onOpenNavEditor: () -> Unit
) {
    val accent = LocalMeowAccent.current
    val allItems = remember(navConfig.items) { navConfig.items.sortedBy { it.order } }

    Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("All Destinations", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Hidden navigation buttons stay accessible here",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onOpenNavEditor) { Text("Edit Bar") }
        }
        LazyVerticalGrid(
            flingBehavior = currentMeowFlingBehavior(),
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(allItems, key = { it.id.name }, contentType = { "dest_tile" }) { item ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelectDestination(item.id) }
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = IconCatalog.resolve(item.iconKey),
                            contentDescription = item.displayLabel,
                            tint = if (item.visibleInPrimary) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(item.displayLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
