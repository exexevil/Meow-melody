package com.meowmelody.music.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class LyricsTextReaderTest {

    @Test
    fun readsUtf8TextWithoutChangingContent() {
        val expected = "Meow Melody\\nবাংলা lyrics – café"
        val actual = LyricsTextReader.readUtf8(
            ByteArrayInputStream(expected.toByteArray(Charsets.UTF_8)),
            maxBytes = 1_024L,
            maxCharacters = 1_024L
        )
        assertEquals(expected, actual)
    }

    @Test
    fun rejectsInputPastConfiguredByteLimit() {
        val error = try {
            LyricsTextReader.readUtf8(
                ByteArrayInputStream(ByteArray(32) { 65 }),
                maxBytes = 8L,
                maxCharacters = 128L
            )
            null
        } catch (caught: IOException) {
            caught
        }
        assertTrue(error?.message.orEmpty().contains("configured 1 MB limit"))
    }

    @Test
    fun rejectsInputPastHeapAwareCharacterBudget() {
        val error = try {
            LyricsTextReader.readUtf8(
                ByteArrayInputStream("0123456789".toByteArray()),
                maxBytes = 100L,
                maxCharacters = 4L
            )
            null
        } catch (caught: IOException) {
            caught
        }
        assertTrue(error?.message.orEmpty().contains("available-memory"))
    }

    @Test
    fun exposesRequestedDefaultFileCeiling() {
        assertEquals(500L * 1024L * 1024L, LyricsTextReader.DEFAULT_MAX_BYTES)
    }
}
