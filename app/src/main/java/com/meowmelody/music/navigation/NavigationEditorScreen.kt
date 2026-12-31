package com.meowmelody.music.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meowmelody.music.customization.IconCatalog
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.NavAnimationCurve
import com.meowmelody.music.domain.NavConfig
import com.meowmelody.music.domain.NavDestinationId
import com.meowmelody.music.domain.NavItemConfig
import com.meowmelody.music.domain.NavPlacement
import com.meowmelody.music.domain.NavigationLogic
import com.meowmelody.music.domain.PillIndicatorStyle
import com.meowmelody.music.domain.PillStyle
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

@Composable
fun NavigationEditorScreen(
    config: NavConfig,
    onUpdateConfig: ((NavConfig) -> NavConfig) -> Unit,
    onBack: () -> Unit
) {
    val accent = LocalMeowAccent.current
    var previewSelected by remember { mutableStateOf(config.defaultDestination) }
    var editingItem by remember { mutableStateOf<NavItemConfig?>(null) }
    var iconPickerTarget by remember { mutableStateOf<NavItemConfig?>(null) }
    val sortedItems = remember(config.items) { config.items.sortedBy { it.order } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Navigation Editor", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Drag the preview pill to feel your custom tuning",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onUpdateConfig { NavigationLogic.restoreAll(it) } }) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset navigation")
            }
        }

        // Live interactive finger-following pill preview
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.padding(vertical = 14.dp)) {
                Text(
                    text = "LIVE PREVIEW — DRAG OR TAP",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                PillNavigationBar(
                    config = config,
                    selectedDestination = previewSelected,
                    onSelectDestination = { previewSelected = it },
                    onOpenMore = {},
                    showMoreButton = true
                )
            }
        }

        LazyColumn(

            flingBehavior = currentMeowFlingBehavior(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Pill Style Presets", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PillStyle.entries) { style ->
                        FilterChip(
                            selected = config.pillStyle == style,
                            onClick = { onUpdateConfig { it.copy(pillStyle = style) } },
                            label = { Text(style.displayName) }
                        )
                    }
                }
            }

            item {
                Text("Navigation Placement", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(NavPlacement.entries) { placement ->
                        FilterChip(
                            selected = config.placement == placement,
                            onClick = { onUpdateConfig { it.copy(placement = placement) } },
                            label = { Text(placement.displayName) }
                        )
                    }
                }
            }

            item {
                Text("Indicator Movement", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PillIndicatorStyle.entries) { style ->
                        FilterChip(
                            selected = config.indicatorStyle == style,
                            onClick = { onUpdateConfig { it.copy(indicatorStyle = style) } },
                            label = { Text(style.displayName) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(NavAnimationCurve.entries) { curve ->
                        FilterChip(
                            selected = config.animationCurve == curve,
                            onClick = { onUpdateConfig { it.copy(animationCurve = curve) } },
                            label = { Text(curve.displayName) }
                        )
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Pill Dimensions & Behavior", style = MaterialTheme.typography.titleMedium)

                        LabeledSlider("Corner Radius", "${config.cornerRadiusDp.toInt()} dp", config.cornerRadiusDp, 10f..40f) { v ->
                            onUpdateConfig { it.copy(cornerRadiusDp = v) }
                        }
                        LabeledSlider("Bar Height", "${config.heightDp.toInt()} dp", config.heightDp, 50f..82f) { v ->
                            onUpdateConfig { it.copy(heightDp = v) }
                        }
                        LabeledSlider("Icon Size", "${config.iconSizeDp.toInt()} dp", config.iconSizeDp, 18f..28f) { v ->
                            onUpdateConfig { it.copy(iconSizeDp = v) }
                        }
                        LabeledSlider("Label Size", "${config.labelSizeSp.toInt()} sp", config.labelSizeSp, 9f..14f) { v ->
                            onUpdateConfig { it.copy(labelSizeSp = v) }
                        }
                        LabeledSlider("Transparency", "${(config.transparency * 100).toInt()}%", config.transparency, 0.45f..1.0f) { v ->
                            onUpdateConfig { it.copy(transparency = v) }
                        }
                        LabeledSlider("Animation Speed", "${config.animationSpeedMs} ms", config.animationSpeedMs.toFloat(), 100f..550f) { v ->
                            onUpdateConfig { it.copy(animationSpeedMs = v.toInt()) }
                        }

                        ToggleRow("Show Labels", config.showLabels) { v ->
                            onUpdateConfig { it.copy(showLabels = v) }
                        }
                        ToggleRow("Compact Icon Mode", config.compactMode) { v ->
                            onUpdateConfig { it.copy(compactMode = v) }
                        }
                        ToggleRow("Show Border", config.showBorder) { v ->
                            onUpdateConfig { it.copy(showBorder = v) }
                        }
                        ToggleRow("Finger-Following Drag", config.dragIndicatorEnabled) { v ->
                            onUpdateConfig { it.copy(dragIndicatorEnabled = v) }
                        }
                        ToggleRow("Swipe Between Pages", config.swipeNavigationEnabled) { v ->
                            onUpdateConfig { it.copy(swipeNavigationEnabled = v) }
                        }
                        ToggleRow("Haptic Feedback", config.hapticFeedback) { v ->
                            onUpdateConfig { it.copy(hapticFeedback = v) }
                        }
                        ToggleRow("Auto-Hide On Scroll", config.autoHideOnScroll) { v ->
                            onUpdateConfig { it.copy(autoHideOnScroll = v) }
                        }
                    }
                }
            }

            item {
                Text(
                    "Destinations (Primary vs More Menu)",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Hidden items stay safely accessible from the More directory. At least one primary destination is always preserved.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            itemsIndexed(sortedItems, key = { _, item -> item.id.name }) { index, item ->
                val isDefault = config.defaultDestination == item.id
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (item.visibleInPrimary) accent.copy(alpha = 0.2f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable { iconPickerTarget = item },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = IconCatalog.resolve(item.iconKey),
                                contentDescription = "Change icon",
                                tint = if (item.visibleInPrimary) accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(item.displayLabel, fontWeight = FontWeight.SemiBold)
                                if (isDefault) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "START",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent
                                    )
                                }
                            }
                            Text(
                                if (item.visibleInPrimary) "Shown in navigation bar" else "Moved to More directory",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onUpdateConfig { NavigationLogic.setDefaultDestination(it, item.id) } }) {
                            Icon(
                                Icons.Rounded.Home,
                                contentDescription = "Set default landing screen",
                                tint = if (isDefault) accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { editingItem = item }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Rename destination")
                        }
                        IconButton(
                            enabled = index > 0,
                            onClick = { onUpdateConfig { NavigationLogic.reorder(it, index, index - 1) } }
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                        }
                        IconButton(
                            enabled = index < sortedItems.lastIndex,
                            onClick = { onUpdateConfig { NavigationLogic.reorder(it, index, index + 1) } }
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                        }
                        IconButton(onClick = { onUpdateConfig { NavigationLogic.toggleVisibility(it, item.id) } }) {
                            Icon(
                                imageVector = if (item.visibleInPrimary) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = if (item.visibleInPrimary) "Hide destination" else "Show destination",
                                tint = if (item.visibleInPrimary) accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(100.dp)) }
        }
    }

    editingItem?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.displayLabel) }
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text("Rename \"${target.id.defaultLabel}\"") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Custom label") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateConfig { NavigationLogic.renameItem(it, target.id, text) }
                    editingItem = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) { Text("Cancel") }
            }
        )
    }

    iconPickerTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { iconPickerTarget = null },
            title = { Text("Choose icon for ${target.displayLabel}") },
            text = {
                LazyVerticalGrid(
                    flingBehavior = currentMeowFlingBehavior(),
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.height(240.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(IconCatalog.options) { opt ->
                        val selected = target.iconKey == opt.key
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) accent.copy(alpha = 0.25f) else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (selected) accent else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onUpdateConfig { NavigationLogic.updateIcon(it, target.id, opt.key) }
                                    iconPickerTarget = null
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(opt.icon, contentDescription = opt.label, tint = if (selected) accent else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { iconPickerTarget = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = LocalMeowAccent.current)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
