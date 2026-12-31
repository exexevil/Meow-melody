package com.meowmelody.music.domain

import kotlin.math.roundToInt

object NavigationLogic {

    /**
     * Single source of truth for PillNavigationBar horizontal slot measurements.
     * Ensures indicator position, indicator width, drag progress, and touch targets
     * share the exact same coordinate system with zero double-padding drift.
     */
    data class SlotGeometry(
        val innerWidthPx: Float,
        val itemCount: Int,
        val slotWidthPx: Float
    ) {
        fun slotStartX(index: Int): Float = index * slotWidthPx
        fun indicatorOffsetX(progress: Float): Float =
            progress.coerceIn(0f, (itemCount - 1).coerceAtLeast(0).toFloat()) * slotWidthPx
    }

    fun computeSlotGeometry(innerWidthPx: Float, itemCount: Int): SlotGeometry {
        val safeCount = itemCount.coerceAtLeast(1)
        val safeWidth = innerWidthPx.coerceAtLeast(0f)
        return SlotGeometry(
            innerWidthPx = safeWidth,
            itemCount = safeCount,
            slotWidthPx = if (safeWidth > 0f) safeWidth / safeCount.toFloat() else 0f
        )
    }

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
     * Converts a continuous finger drag X coordinate within the bar's inner content width
     * into a clamped float index for real-time pill indicator interpolation.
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

    /**
     * Pushes [next] onto [history] without duplicating the current top entry.
     * Bounds history length so memory stays tiny during long listening sessions.
     */
    fun pushDestination(
        history: List<NavDestinationId>,
        current: NavDestinationId,
        next: NavDestinationId,
        maxDepth: Int = 24
    ): List<NavDestinationId> {
        if (current == next) return history
        val trimmed = if (history.lastOrNull() == current) history else history + current
        return if (trimmed.size > maxDepth) trimmed.takeLast(maxDepth) else trimmed
    }

    /**
     * Pops the previous destination from [history], or falls back to [defaultDestination]
     * if history is empty and the user is not currently on [defaultDestination].
     * Returns null when the app is truly at its root destination so Android handles Back normally.
     */
    fun resolveBackTarget(
        history: List<NavDestinationId>,
        current: NavDestinationId,
        defaultDestination: NavDestinationId
    ): Pair<NavDestinationId, List<NavDestinationId>>? {
        if (history.isNotEmpty()) {
            val prev = history.last()
            val remaining = history.dropLast(1)
            return if (prev != current) {
                prev to remaining
            } else {
                resolveBackTarget(remaining, current, defaultDestination)
            }
        }
        return if (current != defaultDestination) {
            defaultDestination to emptyList()
        } else {
            null
        }
    }

    /**
     * Merges any newly introduced [NavDestinationId] entries (except [NavDestinationId.MORE])
     * into a persisted [NavConfig] without disturbing existing ordering, custom labels, icons,
     * primary-bar visibility, or default landing screen.
     */
    fun ensureAllDestinationsPresent(config: NavConfig): NavConfig {
        val existingIds = config.items.mapTo(HashSet()) { it.id }
        val defaultsById = NavConfig.defaultNavItems().associateBy { it.id }
        val missing = NavDestinationId.entries.filter { it != NavDestinationId.MORE && it !in existingIds }
        if (missing.isEmpty()) return config
        var nextOrder = (config.items.maxOfOrNull { it.order } ?: -1) + 1
        val merged = config.items.toMutableList()
        for (id in missing) {
            val base = defaultsById[id] ?: NavItemConfig(id = id, visibleInPrimary = false)
            merged.add(base.copy(visibleInPrimary = false, order = nextOrder++))
        }
        return normalizeOrders(config.copy(items = merged.sortedBy { it.order }))
    }

    private fun normalizeOrders(config: NavConfig): NavConfig {
        val reindexed = config.items.mapIndexed { idx, item -> item.copy(order = idx) }
        return config.copy(items = reindexed)
    }
}
