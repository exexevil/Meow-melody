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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.customization.LocalMeowCustomization
import com.meowmelody.music.domain.Album
import com.meowmelody.music.domain.Artist
import com.meowmelody.music.domain.GenreGroup
import com.meowmelody.music.domain.Track
import com.meowmelody.music.ui.components.AlbumCard
import com.meowmelody.music.ui.components.ArtworkImage
import com.meowmelody.music.ui.components.EmptyStateView
import com.meowmelody.music.ui.components.SongRow
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

@Composable
fun AlbumsScreen(
    albums: List<Album>,
    currentTrackId: Long?,
    isLibraryLoaded: Boolean = true,
    onToggleGridList: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = { track -> onAddToQueue(listOf(track)) },
    onToggleHide: (Track) -> Unit = {}
) {
    var selectedAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    val layout = LocalMeowCustomization.current.layoutSettings

    val activeAlbum = albums.firstOrNull { it.id == selectedAlbumId }
    if (activeAlbum != null) {
        CollectionDetailView(
            title = activeAlbum.title,
            subtitle = "${activeAlbum.artist} • ${Formatters.formatTrackCount(activeAlbum.trackCount)} • ${Formatters.formatTotalDuration(activeAlbum.totalDurationMs)}",
            artworkUri = activeAlbum.artworkUri,
            tracks = activeAlbum.tracks,
            currentTrackId = currentTrackId,
            onBack = { selectedAlbumId = null },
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Albums", style = MaterialTheme.typography.displaySmall)
                Text(
                    Formatters.formatAlbumCount(albums.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onToggleGridList) {
                Icon(
                    imageVector = if (layout.albumListMode) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList,
                    contentDescription = "Toggle grid or list view"
                )
            }
        }

        if (albums.isEmpty() && !isLibraryLoaded) {
            Text(
                "Loading albums…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
            )
        } else if (albums.isEmpty()) {
            EmptyStateView("No albums found", "Scan your local library to browse albums.")
        } else if (layout.albumListMode) {
            LazyColumn(
                flingBehavior = currentMeowFlingBehavior(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 180.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(albums, key = { it.id }, contentType = { "album_row" }) { album ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { selectedAlbumId = album.id }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            ArtworkImage(album.artworkUri, album.title, cornerRadius = 12.dp, modifier = Modifier.size(56.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(album.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${album.artist} • ${Formatters.formatTrackCount(album.trackCount)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                flingBehavior = currentMeowFlingBehavior(),
                columns = GridCells.Fixed(layout.albumGridColumns.coerceIn(2, 4)),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 180.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(albums, key = { it.id }, contentType = { "album_card" }) { album ->
                    AlbumCard(album = album, onClick = { selectedAlbumId = album.id })
                }
            }
        }
    }
}

@Composable
fun ArtistsScreen(
    artists: List<Artist>,
    currentTrackId: Long?,
    isLibraryLoaded: Boolean = true,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = { track -> onAddToQueue(listOf(track)) },
    onToggleHide: (Track) -> Unit = {}
) {
    var selectedArtistName by rememberSaveable { mutableStateOf<String?>(null) }
    val active = artists.firstOrNull { it.name == selectedArtistName }
    if (active != null) {
        CollectionDetailView(
            title = active.name,
            subtitle = "${Formatters.formatAlbumCount(active.albumCount)} • ${Formatters.formatTrackCount(active.trackCount)}",
            artworkUri = active.artworkUri,
            tracks = active.tracks,
            currentTrackId = currentTrackId,
            onBack = { selectedArtistName = null },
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
        Text(
            "Artists",
            style = MaterialTheme.typography.displaySmall,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
        )
        if (artists.isEmpty() && !isLibraryLoaded) {
            Text(
                "Loading artists…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
            )
        } else if (artists.isEmpty()) {
            EmptyStateView("No artists found", "Scan your device audio files to organize artists.")
        } else {
            LazyColumn(
                flingBehavior = currentMeowFlingBehavior(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 180.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(artists, key = { it.name }, contentType = { "artist_row" }) { artist ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { selectedArtistName = artist.name }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            ArtworkImage(artist.artworkUri, artist.name, cornerRadius = 28.dp, modifier = Modifier.size(52.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(artist.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${Formatters.formatAlbumCount(artist.albumCount)} • ${Formatters.formatTrackCount(artist.trackCount)}",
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

@Composable
fun GenresScreen(
    genres: List<GenreGroup>,
    currentTrackId: Long?,
    isLibraryLoaded: Boolean = true,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = { track -> onAddToQueue(listOf(track)) },
    onToggleHide: (Track) -> Unit = {}
) {
    var selectedGenreName by rememberSaveable { mutableStateOf<String?>(null) }
    val accent = LocalMeowAccent.current

    val active = genres.firstOrNull { it.name == selectedGenreName }
    if (active != null) {
        CollectionDetailView(
            title = active.name,
            subtitle = "${Formatters.formatTrackCount(active.trackCount)} • ${Formatters.formatTotalDuration(active.totalDurationMs)}",
            artworkUri = active.artworkUri,
            tracks = active.tracks,
            currentTrackId = currentTrackId,
            onBack = { selectedGenreName = null },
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
        Text(
            "Genres",
            style = MaterialTheme.typography.displaySmall,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
        )
        if (genres.isEmpty() && !isLibraryLoaded) {
            Text(
                "Loading genres…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
            )
        } else if (genres.isEmpty()) {
            EmptyStateView("No genres indexed", "Genres appear automatically from your song metadata tags.")
        } else {
            LazyVerticalGrid(
                flingBehavior = currentMeowFlingBehavior(),
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 180.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(genres, key = { it.name }, contentType = { "genre_card" }) { genre ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { selectedGenreName = genre.name }
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(genre.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(Formatters.formatTrackCount(genre.trackCount), color = accent, style = MaterialTheme.typography.labelMedium)
                            Text(Formatters.formatTotalDuration(genre.totalDurationMs), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionDetailView(
    title: String,
    subtitle: String,
    artworkUri: String?,
    tracks: List<Track>,
    currentTrackId: Long?,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onEditMetadata: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = { track -> onAddToQueue(listOf(track)) },
    onToggleHide: (Track) -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        LazyColumn(

            flingBehavior = currentMeowFlingBehavior(),contentPadding = PaddingValues(bottom = 180.dp)) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArtworkImage(artworkUri, title, cornerRadius = 18.dp, sizePx = 384, modifier = Modifier.size(92.dp))
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onPlayTracks(tracks, 0, false) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play")
                    }
                    OutlinedButton(
                        onClick = { onPlayTracks(tracks, 0, true) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Shuffle")
                    }
                }
            }
            itemsIndexed(tracks, key = { _, track -> track.id }, contentType = { _, _ -> "song_row" }) { idx, track ->
                SongRow(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    onClick = { onPlayTracks(tracks, idx, false) },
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
