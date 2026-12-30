package com.meowmelody.music.domain

import kotlin.math.roundToInt

object NavigationLogic {

    fun primaryItems(config: NavConfig): List<NavItemConfig> {
        val visible = config.items.filter { it.visibleInPrimary }.sortedBy { it.order }
        return if (visible.isNotEmpty()) {
            visible
        } else {
            // Always preserve at least one primary destination
            listOf(config.items.minByOrNull { it.order } ?: NavItemConfig(NavDestinationId.HOME))
        }
    }

    fun hiddenItems(config: NavConfig): List<NavItemConfig> {
        val primaryIds = primaryItems(config).map { it.id }.toSet()
        return config.items.filter { it.id !in primaryIds }.sortedBy { it.order }
    }

    fun toggleVisibility(config: NavConfig, targetId: NavDestinationId): NavConfig {
        val currentPrimary = primaryItems(config)
        val target = config.items.firstOrNull { it.id == targetId } ?: return config
        // Prevent hiding the last remaining primary destination
        if (target.visibleInPrimary && currentPrimary.size <= 1) {
            return config
        }
        val updated = config.items.map { item ->
            if (item.id == targetId) item.copy(visibleInPrimary = !item.visibleInPrimary) else item
        }
        val nextDefault = if (config.defaultDestination == targetId && target.visibleInPrimary) {
            updated.firstOrNull { it.visibleInPrimary }?.id ?: NavDestinationId.HOME
        } else {
            config.defaultDestination
        }
        return normalizeOrders(config.copy(items = updated, defaultDestination = nextDefault))
    }

    fun reorder(config: NavConfig, fromIndex: Int, toIndex: Int): NavConfig {
        val sorted = config.items.sortedBy { it.order }.toMutableList()
        if (fromIndex !in sorted.indices || toIndex !in sorted.indices || fromIndex == toIndex) {
            return config
        }
        val moved = sorted.removeAt(fromIndex)
        sorted.add(toIndex, moved)
        return normalizeOrders(config.copy(items = sorted))
    }

    fun renameItem(config: NavConfig, targetId: NavDestinationId, newLabel: String): NavConfig {
        val cleaned = newLabel.trim().take(20)
        val updated = config.items.map { item ->
            if (item.id == targetId) item.copy(customLabel = cleaned.ifBlank { null }) else item
        }
        return config.copy(items = updated)
    }

    fun updateIcon(config: NavConfig, targetId: NavDestinationId, iconKey: String): NavConfig {
        val updated = config.items.map { item ->
            if (item.id == targetId) item.copy(iconKey = iconKey) else item
        }
        return config.copy(items = updated)
    }

    fun setDefaultDestination(config: NavConfig, targetId: NavDestinationId): NavConfig {
        val updated = config.items.map { item ->
            if (item.id == targetId) item.copy(visibleInPrimary = true) else item
        }
        return config.copy(items = updated, defaultDestination = targetId)
    }

    fun restoreAll(config: NavConfig): NavConfig {
        return NavConfig(
            pillStyle = config.pillStyle,
            placement = config.placement,
            indicatorStyle = config.indicatorStyle
        )
    }

    /**
     * Converts a continuous finger drag X coordinate within a navigation bar into
     * a clamped float index for real-time pill indicator interpolation.
     */
    fun calculateDragProgress(
        pointerX: Float,
        totalWidth: Float,
        itemCount: Int
    ): Float {
        if (itemCount <= 1 || totalWidth <= 0f) return 0f
        val itemWidth = totalWidth / itemCount.toFloat()
        val centered = (pointerX - itemWidth / 2f) / itemWidth
        return centered.coerceIn(0f, (itemCount - 1).toFloat())
    }

    fun resolveDropIndex(progress: Float, itemCount: Int): Int {
        if (itemCount <= 1) return 0
        return progress.roundToInt().coerceIn(0, itemCount - 1)
    }

    /**
     * Computes elastic stretch factor for the sliding pill capsule while moving between destinations.
     */
    fun elasticStretchFactor(fractionalProgress: Float): Float {
        val dist = kotlin.math.abs(fractionalProgress - fractionalProgress.roundToInt())
        return 1f + (dist * 0.42f).coerceIn(0f, 0.21f)
    }

    private fun normalizeOrders(config: NavConfig): NavConfig {
        val reindexed = config.items.mapIndexed { idx, item -> item.copy(order = idx) }
        return config.copy(items = reindexed)
    }
}
