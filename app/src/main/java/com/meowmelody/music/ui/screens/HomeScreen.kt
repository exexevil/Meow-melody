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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.customization.LocalMeowCustomization
import com.meowmelody.music.domain.Album
import com.meowmelody.music.domain.Artist
import com.meowmelody.music.domain.HomeSectionId
import com.meowmelody.music.domain.LibraryEmptyStateMode
import com.meowmelody.music.domain.LibraryScanState
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.Playlist
import com.meowmelody.music.domain.StartupLogic
import com.meowmelody.music.domain.Track
import com.meowmelody.music.ui.components.AlbumCard
import com.meowmelody.music.ui.components.ArtworkImage
import com.meowmelody.music.ui.components.EmptyStateView
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

@Composable
fun HomeScreen(
    tracks: List<Track>,
    recentlyPlayed: List<Track>,
    recentlyAdded: List<Track>,
    favorites: List<Track>,
    mostPlayed: List<Track>,
    albums: List<Album>,
    artists: List<Artist>,
    playlists: List<Playlist>,
    currentTrack: Track?,
    scanState: LibraryScanState,
    hasAudioPermission: Boolean,
    isLibraryLoaded: Boolean = true,
    onRequestPermission: () -> Unit,
    onRescan: () -> Unit,
    onPlayTrack: (List<Track>, Int, Boolean) -> Unit,
    onNavigate: (NavDestinationId) -> Unit,
    onOpenNavEditor: () -> Unit,
    onOpenAlbum: (Album) -> Unit
) {
    val accent = LocalMeowAccent.current
    val custom = LocalMeowCustomization.current
    val orderedSections = remember(custom.homeSections) {
        custom.homeSections.filter { it.visible }.sortedBy { it.order }
    }
    val emptyStateMode = StartupLogic.resolveLibraryEmptyState(
        hasAudioPermission = hasAudioPermission,
        isLibraryLoaded = isLibraryLoaded,
        trackCount = tracks.size,
        isScanning = scanState.isScanning
    )

    LazyColumn(

        flingBehavior = currentMeowFlingBehavior(),
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent),
        contentPadding = PaddingValues(top = 12.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Meow Melody ♫",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (!isLibraryLoaded && tracks.isEmpty()) {
                            "Loading offline library…"
                        } else {
                            "${Formatters.formatTrackCount(tracks.size)} • Offline Library"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onNavigate(NavDestinationId.SEARCH) }) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search")
                }
                IconButton(onClick = onRescan) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Rescan library")
                }
                IconButton(onClick = { onNavigate(NavDestinationId.SETTINGS) }) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                }
            }
        }

        if (scanState.isScanning) {
            item {
                Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                    Text(scanState.statusMessage, style = MaterialTheme.typography.labelMedium, color = accent)
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape),
                        color = accent
                    )
                }
            }
        }

        if (!hasAudioPermission) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("Allow access to your offline music", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Meow Melody scans audio directly from your device using Android MediaStore. No internet or account is required.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(onClick = onRequestPermission) { Text("Grant Audio Permission") }
                    }
                }
            }
        }

        if (emptyStateMode == LibraryEmptyStateMode.LOADING_CACHE) {
            item(key = "home_cache_loading") {
                Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                    Text(
                        "Restoring cached tracks…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape),
                        color = accent.copy(alpha = 0.65f)
                    )
                }
            }
        } else if (emptyStateMode == LibraryEmptyStateMode.EMPTY_CONFIRMED) {
            item(key = "home_empty_confirmed") {
                EmptyStateView(
                    title = "No local audio files found",
                    subtitle = "Add MP3, FLAC, OGG, M4A, or WAV files to your device and tap rescan.",
                    actionLabel = "Scan Library",
                    onAction = onRescan
                )
            }
        }

        orderedSections.forEach { section ->
            when (section.id) {
                HomeSectionId.QUICK_SHORTCUTS -> item(key = "sec_quick") {
                    LazyRow(
                        flingBehavior = currentMeowFlingBehavior(),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            QuickActionPill("Shuffle All", Icons.Rounded.Shuffle) {
                                if (tracks.isNotEmpty()) onPlayTrack(tracks, 0, true)
                            }
                        }
                        item {
                            QuickActionPill("Meow AI", Icons.Rounded.AutoAwesome) { onNavigate(NavDestinationId.MEOW_AI) }
                        }
                        item {
                            QuickActionPill("Favorites", Icons.Rounded.Favorite) { onNavigate(NavDestinationId.FAVORITES) }
                        }
                        item {
                            QuickActionPill("Folders", Icons.Rounded.Folder) { onNavigate(NavDestinationId.FOLDERS) }
                        }
                        item {
                            QuickActionPill("Equalizer", Icons.Rounded.Equalizer) { onNavigate(NavDestinationId.EQUALIZER) }
                        }
                        item {
                            QuickActionPill("Pill Nav", Icons.Rounded.Tune, onOpenNavEditor)
                        }
                    }
                }

                HomeSectionId.CONTINUE_LISTENING -> if (currentTrack != null) {
                    item(key = "sec_continue") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { onPlayTrack(listOf(currentTrack), 0, false) },
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(accent.copy(alpha = 0.22f), MaterialTheme.colorScheme.surface)
                                        )
                                    )
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ArtworkImage(
                                    artworkUri = currentTrack.artworkUri,
                                    contentDescription = currentTrack.title,
                                    cornerRadius = 16.dp,
                                    modifier = Modifier.size(60.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("CONTINUE LISTENING", style = MaterialTheme.typography.labelSmall, color = accent)
                                    Text(currentTrack.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(currentTrack.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", tint = MaterialTheme.colorScheme.onPrimary)
                                }
                            }
                        }
                    }
                }

                HomeSectionId.RECENTLY_PLAYED -> if (recentlyPlayed.isNotEmpty()) {
                    item(key = "sec_recent_played") {
                        TrackShelfSection("Recently Played", recentlyPlayed, onPlayTrack)
                    }
                }

                HomeSectionId.RECENTLY_ADDED -> if (recentlyAdded.isNotEmpty()) {
                    item(key = "sec_recent_added") {
                        TrackShelfSection("Recently Added", recentlyAdded, onPlayTrack)
                    }
                }

                HomeSectionId.FAVORITES -> if (favorites.isNotEmpty()) {
                    item(key = "sec_favs") {
                        TrackShelfSection("Favorites", favorites, onPlayTrack)
                    }
                }

                HomeSectionId.MOST_PLAYED -> if (mostPlayed.isNotEmpty()) {
                    item(key = "sec_most_played") {
                        TrackShelfSection("Most Played", mostPlayed, onPlayTrack)
                    }
                }

                HomeSectionId.RECENT_ALBUMS -> if (albums.isNotEmpty()) {
                    item(key = "sec_albums") {
                        Column {
                            Text(
                                "Albums",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                            )
                            LazyRow(
                                flingBehavior = currentMeowFlingBehavior(),
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(albums.take(10), key = { it.id }, contentType = { "album_card" }) { album ->
                                    AlbumCard(
                                        album = album,
                                        onClick = { onOpenAlbum(album) },
                                        modifier = Modifier.width(154.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HomeSectionId.FREQUENT_ARTISTS -> if (artists.isNotEmpty()) {
                    item(key = "sec_artists") {
                        Column {
                            Text(
                                "Artists",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                            )
                            LazyRow(
                                flingBehavior = currentMeowFlingBehavior(),
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artists.take(10), key = { it.name }, contentType = { "artist_chip" }) { artist ->
                                    Column(
                                        modifier = Modifier
                                            .width(96.dp)
                                            .clickable { onNavigate(NavDestinationId.ARTISTS) },
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        ArtworkImage(
                                            artworkUri = artist.artworkUri,
                                            contentDescription = artist.name,
                                            cornerRadius = 48.dp,
                                            sizePx = 160,
                                            modifier = Modifier.size(80.dp)
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = artist.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HomeSectionId.RECENT_PLAYLISTS -> if (playlists.isNotEmpty()) {
                    item(key = "sec_playlists") {
                        Column {
                            Text(
                                "Playlists",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                            )
                            LazyRow(
                                flingBehavior = currentMeowFlingBehavior(),
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(playlists.take(8), key = { it.id }, contentType = { "playlist_card" }) { pl ->
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.clickable { onNavigate(NavDestinationId.PLAYLISTS) }
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                                            Text(pl.name, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                Formatters.formatTrackCount(pl.trackIds.size),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val accent = LocalMeowAccent.current
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun TrackShelfSection(
    title: String,
    tracks: List<Track>,
    onPlayTrack: (List<Track>, Int, Boolean) -> Unit
) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
        )
        LazyRow(
            flingBehavior = currentMeowFlingBehavior(),
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(tracks, key = { _, t -> "${title}_${t.id}" }, contentType = { _, _ -> "track_shelf_card" }) { idx, track ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .width(142.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onPlayTrack(tracks, idx, false) }
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        ArtworkImage(
                            artworkUri = track.artworkUri,
                            contentDescription = track.title,
                            cornerRadius = 14.dp,
                            sizePx = 240,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(126.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
