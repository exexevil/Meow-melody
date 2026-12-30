package com.meowmelody.music

import com.meowmelody.music.domain.NavConfig
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.NavItemConfig
import com.meowmelody.music.domain.NavigationLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun slotGeometrySharesConsistentCoordinatesWithZeroDoublePaddingDrift() {
        val geom = NavigationLogic.computeSlotGeometry(innerWidthPx = 600f, itemCount = 6)
        assertEquals(100f, geom.slotWidthPx, 0.001f)
        assertEquals(0f, geom.slotStartX(0), 0.001f)
        assertEquals(300f, geom.slotStartX(3), 0.001f)
        assertEquals(250f, geom.indicatorOffsetX(2.5f), 0.001f)
        assertEquals(500f, geom.indicatorOffsetX(99f), 0.001f)
        assertEquals(0f, geom.indicatorOffsetX(-5f), 0.001f)
    }

    @Test
    fun pushDestinationDeduplicatesAndBoundsDepth() {
        var history = emptyList<NavDestinationId>()
        history = NavigationLogic.pushDestination(history, NavDestinationId.HOME, NavDestinationId.HOME)
        assertTrue(history.isEmpty())

        history = NavigationLogic.pushDestination(history, NavDestinationId.HOME, NavDestinationId.SONGS)
        assertEquals(listOf(NavDestinationId.HOME), history)

        history = NavigationLogic.pushDestination(history, NavDestinationId.SONGS, NavDestinationId.ALBUMS)
        assertEquals(listOf(NavDestinationId.HOME, NavDestinationId.SONGS), history)

        // Bound maxDepth
        val big = NavigationLogic.pushDestination(
            history = List(30) { NavDestinationId.SONGS },
            current = NavDestinationId.ALBUMS,
            next = NavDestinationId.FOLDERS,
            maxDepth = 10
        )
        assertEquals(10, big.size)
        assertEquals(NavDestinationId.ALBUMS, big.last())
    }

    @Test
    fun resolveBackTargetPopsHistoryFallsBackToDefaultAndReturnsNullAtRoot() {
        val history = listOf(NavDestinationId.HOME, NavDestinationId.SONGS)
        val first = NavigationLogic.resolveBackTarget(history, NavDestinationId.ALBUMS, NavDestinationId.HOME)
        assertEquals(NavDestinationId.SONGS, first?.first)
        assertEquals(listOf(NavDestinationId.HOME), first?.second)

        val fallback = NavigationLogic.resolveBackTarget(emptyList(), NavDestinationId.FOLDERS, NavDestinationId.HOME)
        assertEquals(NavDestinationId.HOME, fallback?.first)
        assertTrue(fallback?.second?.isEmpty() == true)

        val atRoot = NavigationLogic.resolveBackTarget(emptyList(), NavDestinationId.HOME, NavDestinationId.HOME)
        assertNull(atRoot)
    }
}
