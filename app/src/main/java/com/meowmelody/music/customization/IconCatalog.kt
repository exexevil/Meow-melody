package com.meowmelody.music.customization

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.ui.graphics.vector.ImageVector

data class IconOption(
    val key: String,
    val label: String,
    val icon: ImageVector
)

object IconCatalog {
    val options: List<IconOption> = listOf(
        IconOption("home", "Home", Icons.Rounded.Home),
        IconOption("music_note", "Music Note", Icons.Rounded.MusicNote),
        IconOption("audiotrack", "Audio Track", Icons.Rounded.Audiotrack),
        IconOption("library_music", "Library", Icons.Rounded.LibraryMusic),
        IconOption("album", "Album", Icons.Rounded.Album),
        IconOption("person", "Artist", Icons.Rounded.Person),
        IconOption("folder", "Folder", Icons.Rounded.Folder),
        IconOption("queue_music", "Playlists", Icons.Rounded.QueueMusic),
        IconOption("playlist_play", "Queue", Icons.Rounded.PlaylistPlay),
        IconOption("favorite", "Favorites", Icons.Rounded.Favorite),
        IconOption("star", "Star", Icons.Rounded.Star),
        IconOption("category", "Genres", Icons.Rounded.Category),
        IconOption("search", "Search", Icons.Rounded.Search),
        IconOption("equalizer", "Equalizer", Icons.Rounded.Equalizer),
        IconOption("graphic_eq", "Wave", Icons.Rounded.GraphicEq),
        IconOption("headphones", "Headphones", Icons.Rounded.Headphones),
        IconOption("tune", "Tune", Icons.Rounded.Tune),
        IconOption("auto_awesome", "Spark", Icons.Rounded.AutoAwesome),
        IconOption("grid_view", "Grid", Icons.Rounded.GridView),
        IconOption("settings", "Settings", Icons.Rounded.Settings)
    )

    fun resolve(key: String): ImageVector {
        return options.firstOrNull { it.key == key }?.icon ?: Icons.Rounded.MusicNote
    }
}
