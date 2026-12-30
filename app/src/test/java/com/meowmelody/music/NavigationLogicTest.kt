package com.meowmelody.music

import com.meowmelody.music.domain.NavConfig
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.NavItemConfig
import com.meowmelody.music.domain.NavigationLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationLogicTest {

    @Test
    fun preventsHidingLastPrimaryDestination() {
        val onlyOne = NavConfig(
            items = listOf(
                NavItemConfig(NavDestinationId.HOME, visibleInPrimary = true, order = 0),
                NavItemConfig(NavDestinationId.SONGS, visibleInPrimary = false, order = 1)
            )
        )
        val after = NavigationLogic.toggleVisibility(onlyOne, NavDestinationId.HOME)
        assertEquals(1, NavigationLogic.primaryItems(after).size)
        assertEquals(NavDestinationId.HOME, NavigationLogic.primaryItems(after).first().id)
    }

    @Test
    fun reorderRenameAndUpdateIconPersistCleanly() {
        val initial = NavConfig()
        val reordered = NavigationLogic.reorder(initial, 0, 2)
        val firstThree = reordered.items.sortedBy { it.order }.take(3).map { it.id }
        assertEquals(NavDestinationId.SONGS, firstThree[0])
        assertEquals(NavDestinationId.HOME, firstThree[2])

        val renamed = NavigationLogic.renameItem(reordered, NavDestinationId.HOME, "Lounge")
        assertEquals("Lounge", renamed.items.first { it.id == NavDestinationId.HOME }.displayLabel)

        val iconChanged = NavigationLogic.updateIcon(renamed, NavDestinationId.HOME, "star")
        assertEquals("star", iconChanged.items.first { it.id == NavDestinationId.HOME }.iconKey)
    }

    @Test
    fun dragProgressInterpolatesContinuouslyAndClamps() {
        assertEquals(0f, NavigationLogic.calculateDragProgress(-20f, 500f, 5), 0.001f)
        assertEquals(4f, NavigationLogic.calculateDragProgress(600f, 500f, 5), 0.001f)
        assertEquals(2f, NavigationLogic.calculateDragProgress(250f, 500f, 5), 0.001f)
        assertEquals(2, NavigationLogic.resolveDropIndex(2.4f, 5))
        assertEquals(3, NavigationLogic.resolveDropIndex(2.6f, 5))
        assertTrue(NavigationLogic.elasticStretchFactor(1.5f) > 1.0f)
        assertEquals(1.0f, NavigationLogic.elasticStretchFactor(2.0f), 0.001f)
    }
}
