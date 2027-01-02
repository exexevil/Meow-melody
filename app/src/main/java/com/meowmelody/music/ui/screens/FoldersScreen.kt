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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.FolderNode
import com.meowmelody.music.domain.Track
import com.meowmelody.music.ui.components.ArtworkImage
import com.meowmelody.music.ui.components.EmptyStateView
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

@Composable
fun FoldersScreen(
    folders: List<FolderNode>,
    currentTrackId: Long?,
    isLibraryLoaded: Boolean = true,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onExcludeFolder: (String) -> Unit,
    onPlayNext: (Track) -> Unit = { track -> onAddToQueue(listOf(track)) },
    onToggleHide: (Track) -> Unit = {}
) {
    var selectedFolderPath by rememberSaveable { mutableStateOf<String?>(null) }
    val accent = LocalMeowAccent.current

    val active = folders.firstOrNull { it.path == selectedFolderPath }
    if (active != null) {
        CollectionDetailView(
            title = active.name,
            subtitle = "${active.path} • ${Formatters.formatTrackCount(active.trackCount)}",
            artworkUri = active.artworkUri,
            tracks = active.tracks,
            currentTrackId = currentTrackId,
            onBack = { selectedFolderPath = null },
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
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text("Folders", style = MaterialTheme.typography.displaySmall)
            Text(
                "${folders.size} music directories",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (folders.isEmpty() && !isLibraryLoaded) {
            Text(
                "Loading folders…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
            )
        } else if (folders.isEmpty()) {
            EmptyStateView("No folders indexed", "Grant storage access to browse music folders directly.")
        } else {
            LazyColumn(
                flingBehavior = currentMeowFlingBehavior(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 180.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(folders, key = { it.path }, contentType = { "folder_row" }) { folder ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { selectedFolderPath = folder.path }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (folder.artworkUri != null) {
                                ArtworkImage(folder.artworkUri, folder.name, cornerRadius = 12.dp, modifier = Modifier.size(48.dp))
                            } else {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = accent, modifier = Modifier.size(40.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(folder.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${Formatters.formatTrackCount(folder.trackCount)} • ${Formatters.formatTotalDuration(folder.totalDurationMs)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    folder.path,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onPlayTracks(folder.tracks, 0, true) }) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle folder", tint = accent)
                            }
                            IconButton(onClick = { onExcludeFolder(folder.path) }) {
                                Icon(Icons.Rounded.Block, contentDescription = "Exclude folder")
                            }
                        }
                    }
                }
            }
        }
    }
}
