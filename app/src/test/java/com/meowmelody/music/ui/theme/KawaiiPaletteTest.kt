package com.meowmelody.music.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class KawaiiPaletteTest {

    private fun contrastRatio(foreground: Color, background: Color): Float {
        val first = foreground.luminance()
        val second = background.luminance()
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    @Test
    fun `Kawaii canvas and cards use a genuinely dark palette`() {
        val palette = KawaiiPalette()
        assertTrue(palette.backgroundTop.luminance() < 0.01f)
        assertTrue(palette.backgroundMid.luminance() < 0.02f)
        assertTrue(palette.backgroundBottom.luminance() < 0.01f)
        assertTrue(palette.cardSurface.luminance() < 0.03f)
    }

    @Test
    fun `primary and secondary text keep accessible contrast on dark cards`() {
        val palette = KawaiiPalette()
        val renderedCard = palette.cardSurface.compositeOver(palette.backgroundMid)

        assertTrue(contrastRatio(palette.inkPrimary, renderedCard) >= 4.5f)
        assertTrue(contrastRatio(palette.inkSecondary, renderedCard) >= 4.5f)
    }

    @Test
    fun `bright play control uses a dark high contrast foreground`() {
        val palette = KawaiiPalette()
        assertTrue(contrastRatio(palette.buttonOnPrimary, palette.buttonPrimary) >= 4.5f)
    }

    @Test
    fun `cream cat mascot retains a dark readable outline`() {
        val palette = KawaiiPalette()
        val creamFur = Color(0xFFFFFCF9)
        assertTrue(contrastRatio(palette.mascotOutline, creamFur) >= 4.5f)
    }
}
