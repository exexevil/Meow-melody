package com.meowmelody.music.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meowmelody.music.customization.IconCatalog
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.customization.contrastingOnColor
import com.meowmelody.music.customization.parseHexColor
import com.meowmelody.music.domain.NavAnimationCurve
import com.meowmelody.music.domain.NavConfig
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.NavItemConfig
import com.meowmelody.music.domain.NavigationLogic
import com.meowmelody.music.domain.PillIndicatorStyle
import com.meowmelody.music.domain.PillStyle
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Re-engineered Finger-Following Pill Navigation Bar.
 *
 * Key fixes over previous version:
 * - Single shared [NavigationLogic.SlotGeometry] computed strictly from the inner content width
 *   AFTER horizontal padding (fixes the old double-12dp subtraction & indicator misalignment).
 * - Direct [mutableFloatStateOf] updates during active horizontal drag — ZERO coroutine launches
 *   per drag pixel and zero animation lag fighting the finger.
 * - Indicator position & elastic stretch are read exclusively inside placement/graphicsLayer
 *   lambdas so the entire bar doesn't recompose on every frame.
 * - Syncs accurately with HorizontalPager progress, item count changes, reordering, and hides.
 */
@Composable
fun PillNavigationBar(
    config: NavConfig,
    selectedDestination: NavDestinationId,
    onSelectDestination: (NavDestinationId) -> Unit,
    onOpenMore: () -> Unit,
    modifier: Modifier = Modifier,
    pagerPositionOverride: Float? = null,
    showMoreButton: Boolean = true,
    animationsEnabled: Boolean = true
) {
    val primaryItems = remember(config.items) { NavigationLogic.primaryItems(config) }
    val allSlots = remember(primaryItems, showMoreButton) {
        if (showMoreButton) {
            primaryItems + NavItemConfig(id = NavDestinationId.MORE, iconKey = "grid_view", order = 999)
        } else {
            primaryItems
        }
    }

    val maxSlotIndex = (allSlots.size - 1).coerceAtLeast(0)
    val selectedIndex = allSlots.indexOfFirst { it.id == selectedDestination }.coerceIn(0, maxSlotIndex)
    val accent = LocalMeowAccent.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // Single Animatable used ONLY for smooth settle transitions; active drag writes directly to dragPos!
    val settleAnim = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var innerWidthPx by remember { mutableFloatStateOf(0f) }
    var lastHapticIndex by remember { mutableIntStateOf(selectedIndex) }

    val animSpec: AnimationSpec<Float> = remember(config.animationCurve, config.animationSpeedMs, animationsEnabled) {
        if (!animationsEnabled) {
            tween(durationMillis = 0)
        } else {
            when (config.animationCurve) {
                NavAnimationCurve.SPRING_FLUID -> spring(
                    dampingRatio = 0.76f,
                    stiffness = Spring.StiffnessMediumLow
                )
                NavAnimationCurve.SPRING_SNAPPY -> spring(
                    dampingRatio = 0.88f,
                    stiffness = Spring.StiffnessMedium
                )
                NavAnimationCurve.EASE_OUT -> tween(
                    durationMillis = config.animationSpeedMs.coerceIn(80, 600),
                    easing = FastOutSlowInEasing
                )
                NavAnimationCurve.LINEAR -> tween(
                    durationMillis = config.animationSpeedMs.coerceIn(80, 600),
                    easing = LinearEasing
                )
            }
        }
    }

    val latestPagerOverride by androidx.compose.runtime.rememberUpdatedState(pagerPositionOverride)

    // Current visual float position read inside layout/graphicsLayer lambdas
    val currentVisualPos: () -> Float = {
        val pagerOverride = latestPagerOverride
        when {
            isDragging -> dragPos
            pagerOverride != null -> pagerOverride.coerceIn(0f, maxSlotIndex.toFloat())
            else -> settleAnim.value.coerceIn(0f, maxSlotIndex.toFloat())
        }
    }

    // Active discrete slot for color tint changes (derived so recomposition only triggers when slot changes)
    val highlightedIndex by remember(allSlots.size) {
        derivedStateOf {
            NavigationLogic.resolveDropIndex(currentVisualPos(), allSlots.size)
        }
    }

    // Animate settleAnim smoothly when selection changes externally (tap, back nav, or slot reorder)
    LaunchedEffect(selectedIndex, allSlots.size) {
        if (!isDragging && latestPagerOverride == null) {
            settleAnim.animateTo(selectedIndex.toFloat(), animSpec)
        }
    }

    // Keep settleAnim anchored when pager drives position so releasing a drag snaps smoothly
    LaunchedEffect(pagerPositionOverride, isDragging) {
        if (!isDragging && pagerPositionOverride != null) {
            val clamped = pagerPositionOverride.coerceIn(0f, maxSlotIndex.toFloat())
            settleAnim.snapTo(clamped)
        }
    }

    val isGlass = config.pillStyle == PillStyle.GLASS_PILL || config.pillStyle == PillStyle.FLOATING_BOTTOM
    val isOutline = config.pillStyle == PillStyle.OUTLINE_CAPSULE
    val isMinimal = config.pillStyle == PillStyle.MINIMAL_PILL
    val isCompact = config.compactMode || config.pillStyle == PillStyle.COMPACT_ICON_PILL
    val showLabelsEffective = config.showLabels && !isCompact

    val containerBg = parseHexColor(
        config.customBackgroundHex,
        MaterialTheme.colorScheme.surface
    ).copy(
        alpha = when {
            isMinimal -> 0.96f
            isOutline -> 0.45f
            isGlass -> config.transparency.coerceIn(0.45f, 0.96f)
            else -> config.transparency.coerceIn(0.65f, 1.0f)
        }
    )

    val pillColor = parseHexColor(config.customSelectedPillHex, accent).let {
        when (config.pillStyle) {
            PillStyle.FILLED_CAPSULE -> it
            PillStyle.GLASS_PILL -> it.copy(alpha = 0.24f)
            PillStyle.OUTLINE_CAPSULE -> Color.Transparent
            else -> it.copy(alpha = 0.22f)
        }
    }

    val activeTextFallback = if (config.pillStyle == PillStyle.FILLED_CAPSULE) {
        contrastingOnColor(parseHexColor(config.customSelectedPillHex, accent))
    } else {
        accent
    }
    val selectedContentColor = parseHexColor(config.customSelectedTextHex, activeTextFallback)
    val unselectedContentColor = parseHexColor(
        config.customUnselectedTextHex,
        MaterialTheme.colorScheme.onSurfaceVariant
    )

    val outerRadius = config.cornerRadiusDp.coerceIn(10f, 40f).dp
    val barHeight = if (isCompact) (config.heightDp - 10f).coerceAtLeast(48f).dp else config.heightDp.coerceIn(50f, 84f).dp
    val outerPadding = if (
        config.pillStyle == PillStyle.FLOATING_PILL ||
        config.pillStyle == PillStyle.FLOATING_BOTTOM ||
        config.pillStyle == PillStyle.GLASS_PILL
    ) {
        config.pillHorizontalPaddingDp.dp
    } else {
        0.dp
    }
    val innerPadH = 6.dp
    val innerPadV = 6.dp

    val borderBrush = remember(isGlass) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isGlass) 0.30f else 0.14f),
                Color.White.copy(alpha = 0.06f)
            )
        )
    }

    val geometry = remember(innerWidthPx, allSlots.size) {
        NavigationLogic.computeSlotGeometry(innerWidthPx = innerWidthPx, itemCount = allSlots.size)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = outerPadding)
            .shadow(
                elevation = if (isMinimal) 0.dp else config.shadowElevationDp.dp,
                shape = RoundedCornerShape(outerRadius),
                clip = false
            )
            .clip(RoundedCornerShape(outerRadius))
            .background(containerBg)
            .then(
                if (config.showBorder || isOutline) {
                    Modifier.border(
                        width = if (isOutline) 1.2.dp else 0.9.dp,
                        brush = borderBrush,
                        shape = RoundedCornerShape(outerRadius)
                    )
                } else Modifier
            )
            .height(barHeight)
            // Apply inner padding FIRST so innerWidthPx & pointerInput share the exact same box!
            .padding(horizontal = innerPadH, vertical = innerPadV)
            .onSizeChanged { innerWidthPx = it.width.toFloat() }
            .then(
                if (config.dragIndicatorEnabled && allSlots.size > 1) {
                    Modifier.pointerInput(allSlots, config.hapticFeedback, animSpec) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val target = NavigationLogic.calculateDragProgress(
                                    pointerX = offset.x,
                                    totalWidth = size.width.toFloat(),
                                    itemCount = allSlots.size
                                )
                                dragPos = target
                                isDragging = true
                                lastHapticIndex = NavigationLogic.resolveDropIndex(target, allSlots.size)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                // Direct state write — ZERO coroutine launch per pointer frame!
                                val target = NavigationLogic.calculateDragProgress(
                                    pointerX = change.position.x,
                                    totalWidth = size.width.toFloat(),
                                    itemCount = allSlots.size
                                )
                                dragPos = target
                                val hoveredIdx = NavigationLogic.resolveDropIndex(target, allSlots.size)
                                if (hoveredIdx != lastHapticIndex) {
                                    lastHapticIndex = hoveredIdx
                                    if (config.hapticFeedback) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            },
                            onDragEnd = {
                                val resolvedIndex = NavigationLogic.resolveDropIndex(dragPos, allSlots.size)
                                val startFrom = dragPos
                                isDragging = false
                                val chosen = allSlots.getOrNull(resolvedIndex)
                                scope.launch {
                                    settleAnim.snapTo(startFrom)
                                    settleAnim.animateTo(resolvedIndex.toFloat(), animSpec)
                                }
                                if (chosen != null) {
                                    if (chosen.id == NavDestinationId.MORE) onOpenMore()
                                    else onSelectDestination(chosen.id)
                                }
                            },
                            onDragCancel = {
                                val startFrom = dragPos
                                isDragging = false
                                scope.launch {
                                    settleAnim.snapTo(startFrom)
                                    settleAnim.animateTo(selectedIndex.toFloat(), animSpec)
                                }
                            }
                        )
                    }
                } else Modifier
            )
    ) {
        // Active sliding pill indicator layer — driven strictly by shared SlotGeometry
        if (geometry.slotWidthPx > 0f) {
            val slotWidthDp = with(density) { geometry.slotWidthPx.toDp() }
            val indicatorRadius = (outerRadius.value - innerPadV.value).coerceAtLeast(8f).dp
            val slotInsetDp = config.itemSpacingDp.coerceIn(0f, 6f).dp

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = geometry.indicatorOffsetX(currentVisualPos()).roundToInt(),
                            y = 0
                        )
                    }
                    .width(slotWidthDp)
                    .fillMaxHeight()
                    .padding(horizontal = slotInsetDp)
                    .graphicsLayer {
                        scaleX = if (config.indicatorStyle == PillIndicatorStyle.ELASTIC_STRETCH && animationsEnabled) {
                            NavigationLogic.elasticStretchFactor(currentVisualPos())
                        } else 1f
                    },
                contentAlignment = Alignment.Center
            ) {
                when (config.indicatorStyle) {
                    PillIndicatorStyle.GLOW_UNDERLINE -> {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .width(slotWidthDp * 0.52f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                    PillIndicatorStyle.OUTLINE_RING -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(indicatorRadius))
                                .border(1.5.dp, accent, RoundedCornerShape(indicatorRadius))
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(indicatorRadius))
                                .background(pillColor)
                                .then(
                                    if (isOutline) Modifier.border(
                                        1.2.dp,
                                        accent.copy(alpha = 0.7f),
                                        RoundedCornerShape(indicatorRadius)
                                    ) else Modifier
                                )
                        )
                    }
                }
            }
        }

        // Foreground destination buttons — equal weight(1f) slots fill the exact same innerWidthPx!
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            allSlots.forEachIndexed { idx, item ->
                val isSelected = highlightedIndex == idx
                val tint by animateColorAsState(
                    targetValue = if (isSelected) selectedContentColor else unselectedContentColor,
                    animationSpec = tween(if (animationsEnabled) 140 else 0),
                    label = "pill_tint_${item.id}"
                )
                val interactionSource = remember { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (config.hapticFeedback) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            if (item.id == NavDestinationId.MORE) {
                                onOpenMore()
                            } else {
                                onSelectDestination(item.id)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (item.id == NavDestinationId.MORE) Icons.Rounded.GridView else IconCatalog.resolve(item.iconKey),
                            contentDescription = item.displayLabel,
                            tint = tint,
                            modifier = Modifier
                                .size(config.iconSizeDp.coerceIn(18f, 30f).dp)
                                .graphicsLayer {
                                    if (animationsEnabled) {
                                        val frac = (1f - abs(currentVisualPos() - idx)).coerceIn(0f, 1f)
                                        val s = 1f + frac * 0.08f
                                        scaleX = s
                                        scaleY = s
                                    }
                                }
                        )
                        if (showLabelsEffective) {
                            Spacer(modifier = Modifier.height(config.iconLabelSpacingDp.coerceIn(0f, 6f).dp))
                            Text(
                                text = item.displayLabel,
                                color = tint,
                                fontSize = config.labelSizeSp.coerceIn(9f, 14f).sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PillNavigationRail(
    config: NavConfig,
    selectedDestination: NavDestinationId,
    onSelectDestination: (NavDestinationId) -> Unit,
    onOpenMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val items = remember(config.items) { NavigationLogic.primaryItems(config) }
    val accent = LocalMeowAccent.current

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .width(86.dp)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        shape = RoundedCornerShape(config.cornerRadiusDp.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = config.transparency.coerceIn(0.6f, 1f)),
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { item ->
                val selected = item.id == selectedDestination
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
                        .clickable { onSelectDestination(item.id) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = IconCatalog.resolve(item.iconKey),
                        contentDescription = item.displayLabel,
                        tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    if (config.showLabels) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = item.displayLabel,
                            fontSize = 10.sp,
                            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onOpenMore() }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = "More",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "More",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
