package com.meowmelody.music

import com.meowmelody.music.data.BackupNameLogic
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupNameLogicTest {

    @Test
    fun keepsPlaylistNameWhenItIsAvailable() {
        assertEquals(
            "Study Mix",
            BackupNameLogic.uniqueRestoredPlaylistName("Study Mix", setOf("Favorites"))
        )
    }

    @Test
    fun addsRestoredSuffixWhenNameAlreadyExists() {
        assertEquals(
            "Study Mix (Restored)",
            BackupNameLogic.uniqueRestoredPlaylistName("Study Mix", setOf("Study Mix"))
        )
    }

    @Test
    fun incrementsSuffixUntilNameIsUniqueWithinSameBackup() {
        assertEquals(
            "Study Mix (Restored 2)",
            BackupNameLogic.uniqueRestoredPlaylistName(
                "Study Mix",
                setOf("Study Mix", "Study Mix (Restored)")
            )
        )
    }

    @Test
    fun blankPlaylistNameUsesRestoredPlaylistFallback() {
        assertEquals(
            "Restored Playlist (Restored)",
            BackupNameLogic.uniqueRestoredPlaylistName(
                " ",
                setOf("Restored Playlist")
            )
        )
    }
}
