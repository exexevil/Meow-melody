package com.meowmelody.music.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.meowmelody.music.ai.DjRecommendation
import com.meowmelody.music.ai.DuplicateAuditGroup
import com.meowmelody.music.ai.LibraryAssistantReport
import com.meowmelody.music.ai.LibraryAssistantUndoSnapshot
import com.meowmelody.music.ai.MoodCategory
import com.meowmelody.music.ai.MoodMixResult
import com.meowmelody.music.ai.OnDeviceAiCoordinator
import com.meowmelody.music.ai.TagCleanupProposal
import com.meowmelody.music.core.Formatters
import com.meowmelody.music.customization.LocalMeowAccent
import com.meowmelody.music.domain.Track
import com.meowmelody.music.ui.components.ArtworkImage
import com.meowmelody.music.ui.components.EmptyStateView
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.meowmelody.music.ui.scroll.currentMeowFlingBehavior

internal enum class MeowAiTab(val label: String) {
    DJ("AI DJ"),
    MOODS("Mood Mixes"),
    ASSISTANT("Library Assistant"),
    DEVICE("Device AI")
}

/**
 * Activity-root scoped state for AI screens. The pager remains lazy, but completed
 * local AI work survives when a destination leaves composition.
 */
internal class MeowAiScreenState {
    val activeTab = mutableStateOf(MeowAiTab.DJ)
    val useSeedTrack = mutableStateOf(true)
    val djRefreshCounter = mutableIntStateOf(0)
    val djItems = mutableStateOf<List<DjRecommendation>>(emptyList())
    val djSubtitle = mutableStateOf("")
    val selectedMood = mutableStateOf(MoodCategory.CHILL)
    val moodMixes = mutableStateOf<List<MoodMixResult>>(emptyList())
    val assistantReport = mutableStateOf<LibraryAssistantReport?>(null)
    val verifiedDuplicates = mutableStateOf<List<DuplicateAuditGroup>?>(null)
    val verifyJob = mutableStateOf<Job?>(null)
    val undoSnapshot = mutableStateOf<LibraryAssistantUndoSnapshot?>(null)
    val pendingProposals = mutableStateOf<List<TagCleanupProposal>?>(null)
    val playlistNamePrompt = mutableStateOf<Pair<String, List<Track>>?>(null)

    // Identity-based request markers avoid hashing a potentially large track library.
    var lastDjTracks: List<Track>? = null
    var lastDjSeedTrackId: Long? = null
    var lastDjUseSeedTrack: Boolean? = null
    var lastDjRefreshCounter: Int? = null
    var hasDjPlan: Boolean = false
    var lastMoodTracks: List<Track>? = null
    var lastAssistantTracks: List<Track>? = null
}

@Composable
internal fun rememberMeowAiScreenState(): MeowAiScreenState = remember { MeowAiScreenState() }

@Composable
internal fun MeowAiScreen(
    tracks: List<Track>,
    currentTrack: Track?,
    aiCoordinator: OnDeviceAiCoordinator,
    screenState: MeowAiScreenState,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onAddToQueue: (List<Track>) -> Unit,
    onSavePlaylist: (String, List<Track>) -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val accent = LocalMeowAccent.current
    val scope = rememberCoroutineScope()

    var activeTab by screenState.activeTab
    var useSeedTrack by screenState.useSeedTrack
    var djRefreshCounter by screenState.djRefreshCounter
    var djItems by screenState.djItems
    var djSubtitle by screenState.djSubtitle

    var selectedMood by screenState.selectedMood
    var moodMixes by screenState.moodMixes

    var assistantReport by screenState.assistantReport
    var verifiedDuplicates by screenState.verifiedDuplicates
    var verifyJob by screenState.verifyJob
    var undoSnapshot by screenState.undoSnapshot

    var pendingProposals by screenState.pendingProposals
    var playlistNamePrompt by screenState.playlistNamePrompt

    val capability = remember(aiCoordinator) { aiCoordinator.inspectCapability() }

    LaunchedEffect(tracks, currentTrack?.id, useSeedTrack, djRefreshCounter) {
        val seedTrackId = if (useSeedTrack) currentTrack?.id else null
        val isSameRequest = screenState.lastDjTracks === tracks &&
            screenState.lastDjSeedTrackId == seedTrackId &&
            screenState.lastDjUseSeedTrack == useSeedTrack &&
            screenState.lastDjRefreshCounter == djRefreshCounter
        if (screenState.hasDjPlan && isSameRequest) return@LaunchedEffect

        val plan = aiCoordinator.generateDjPlan(
            tracks = tracks,
            seedTrack = if (useSeedTrack) currentTrack else null,
            variationSeed = djRefreshCounter
        )
        djItems = plan.items
        djSubtitle = plan.subtitle
        screenState.lastDjTracks = tracks
        screenState.lastDjSeedTrackId = seedTrackId
        screenState.lastDjUseSeedTrack = useSeedTrack
        screenState.lastDjRefreshCounter = djRefreshCounter
        screenState.hasDjPlan = true
    }

    LaunchedEffect(tracks, activeTab) {
        if (activeTab == MeowAiTab.MOODS && screenState.lastMoodTracks !== tracks) {
            moodMixes = aiCoordinator.generateAllMoodMixes(tracks)
            screenState.lastMoodTracks = tracks
        }
        if (activeTab == MeowAiTab.ASSISTANT && screenState.lastAssistantTracks !== tracks) {
            assistantReport = aiCoordinator.auditLibrary(tracks)
            verifiedDuplicates = null
            screenState.lastAssistantTracks = tracks
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Meow AI", style = MaterialTheme.typography.displaySmall)
                Text(
                    "100% offline • Local library & history intelligence",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyRow(

            flingBehavior = currentMeowFlingBehavior(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(MeowAiTab.entries) { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) }
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (tracks.isEmpty() && activeTab != MeowAiTab.DEVICE) {
            EmptyStateView(
                title = "No local tracks yet",
                subtitle = "Scan your device music folders first. Meow AI works entirely offline on your local tracks."
            )
            return@Column
        }

        when (activeTab) {
            MeowAiTab.DJ -> {
                LazyColumn(
                    flingBehavior = currentMeowFlingBehavior(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(djSubtitle.ifBlank { "Ranked from your local listening habits" }, style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (currentTrack != null) {
                                        FilterChip(
                                            selected = useSeedTrack,
                                            onClick = { useSeedTrack = !useSeedTrack },
                                            label = { Text(if (useSeedTrack) "Seed: ${currentTrack.title.take(18)}" else "Full Library") }
                                        )
                                    }
                                    OutlinedButton(onClick = { djRefreshCounter++ }) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Refresh")
                                    }
                                }
                                if (djItems.isNotEmpty()) {
                                    val djTrackList = djItems.map { it.track }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { onPlayTracks(djTrackList, 0, false) }) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Play Mix")
                                        }
                                        OutlinedButton(onClick = {
                                            onAddToQueue(djTrackList)
                                            onStatusMessage("Added ${djTrackList.size} AI DJ tracks to queue")
                                        }) {
                                            Icon(Icons.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Queue")
                                        }
                                        OutlinedButton(onClick = {
                                            playlistNamePrompt = "Meow DJ Mix" to djTrackList
                                        }) {
                                            Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Save")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(djItems, key = { _, item -> "dj_${item.track.id}" }) { index, item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onPlayTracks(djItems.map { it.track }, index, false) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ArtworkImage(item.track.artworkUri, item.track.title, modifier = Modifier.size(46.dp), cornerRadius = 12.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        item.reasons.joinToString(" • ") { it.label },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    enabled = index > 0,
                                    onClick = {
                                        val mutable = djItems.toMutableList()
                                        val moved = mutable.removeAt(index)
                                        mutable.add(index - 1, moved)
                                        djItems = mutable
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    enabled = index < djItems.lastIndex,
                                    onClick = {
                                        val mutable = djItems.toMutableList()
                                        val moved = mutable.removeAt(index)
                                        mutable.add(index + 1, moved)
                                        djItems = mutable
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { djItems = djItems.filterNot { it.track.id == item.track.id } },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(160.dp)) }
                }
            }

            MeowAiTab.MOODS -> {
                val activeMix = moodMixes.firstOrNull { it.mood == selectedMood }
                LazyColumn(
                    flingBehavior = currentMeowFlingBehavior(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        LazyRow(
                            flingBehavior = currentMeowFlingBehavior(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(MoodCategory.entries) { mood ->
                                val count = moodMixes.firstOrNull { it.mood == mood }?.items?.size ?: 0
                                FilterChip(
                                    selected = selectedMood == mood,
                                    onClick = { selectedMood = mood },
                                    label = { Text("${mood.displayName} ($count)") }
                                )
                            }
                        }
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${selectedMood.displayName} Mix", style = MaterialTheme.typography.titleLarge)
                                Text(selectedMood.tagline, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    selectedMood.filterSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val mixTracks = activeMix?.items.orEmpty().map { it.track }
                                if (mixTracks.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { onPlayTracks(mixTracks, 0, false) }) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Play (${mixTracks.size})")
                                        }
                                        OutlinedButton(onClick = {
                                            onAddToQueue(mixTracks)
                                            onStatusMessage("Queued ${mixTracks.size} ${selectedMood.displayName} tracks")
                                        }) {
                                            Text("Queue")
                                        }
                                        OutlinedButton(onClick = {
                                            playlistNamePrompt = "${selectedMood.displayName} Mix" to mixTracks
                                        }) {
                                            Text("Save")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val mixItems = activeMix?.items.orEmpty()
                    if (mixItems.isEmpty()) {
                        item {
                            EmptyStateView(
                                title = "No matching tags for ${selectedMood.displayName}",
                                subtitle = "Add genres, personal tags, or notes to your tracks and Meow AI will organize them here automatically."
                            )
                        }
                    } else {
                        itemsIndexed(mixItems, key = { _, item -> "mood_${selectedMood.name}_${item.track.id}" }) { idx, item ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onPlayTracks(mixItems.map { it.track }, idx, false) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ArtworkImage(item.track.artworkUri, item.track.title, modifier = Modifier.size(44.dp), cornerRadius = 10.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${item.track.artist} • ${Formatters.formatDuration(item.track.durationMs)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        Text(item.factualReasons.joinToString(" • "), style = MaterialTheme.typography.labelSmall, color = accent, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(160.dp)) }
                }
            }

            MeowAiTab.ASSISTANT -> {
                val report = assistantReport
                val dupGroups = verifiedDuplicates ?: report?.duplicateGroups.orEmpty()
                LazyColumn(
                    flingBehavior = currentMeowFlingBehavior(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (report != null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Library Metadata Health", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                        Text("${report.health.healthPercent}%", style = MaterialTheme.typography.titleLarge, color = accent, fontWeight = FontWeight.Bold)
                                    }
                                    LinearProgressIndicator(
                                        progress = { report.health.healthPercent / 100f },
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                                        color = accent
                                    )
                                    Text(
                                        "${report.health.completeTagCount}/${report.health.totalTracks} tracks have complete Artist, Album, Genre & Year tags.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Missing: ${report.health.missingArtistCount} artist • ${report.health.missingAlbumCount} album • ${report.health.missingGenreCount} genre • ${report.health.missingYearCount} year",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        undoSnapshot?.let { snap ->
                            item {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = accent.copy(alpha = 0.16f)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Changes Saved", style = MaterialTheme.typography.titleSmall)
                                            Text(snap.description, style = MaterialTheme.typography.bodySmall)
                                        }
                                        OutlinedButton(onClick = {
                                            scope.launch {
                                                val restored = aiCoordinator.restoreUndoSnapshot(snap)
                                                undoSnapshot = null
                                                onStatusMessage("Restored $restored track(s) to previous metadata")
                                            }
                                        }) {
                                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Undo")
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Tag Cleanup Suggestions (${report.proposals.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (report.proposals.isNotEmpty()) {
                                    TextButton(onClick = { pendingProposals = report.proposals }) {
                                        Text("Review & Apply All")
                                    }
                                }
                            }
                        }

                        if (report.proposals.isEmpty()) {
                            item {
                                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = accent)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text("All filenames and folders look clean!", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        } else {
                            items(report.proposals.take(20), key = { "prop_${it.trackId}" }) { proposal ->
                                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(proposal.originalTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Before: ${proposal.beforeSummary}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("After: ${proposal.afterSummary}", style = MaterialTheme.typography.bodySmall, color = accent)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(proposal.rationale, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                            TextButton(onClick = { pendingProposals = listOf(proposal) }) { Text("Preview") }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Explainable Duplicates (${dupGroups.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (dupGroups.isNotEmpty()) {
                                    if (verifyJob?.isActive == true) {
                                        TextButton(onClick = {
                                            verifyJob?.cancel()
                                            verifyJob = null
                                        }) { Text("Cancel") }
                                    } else {
                                        TextButton(onClick = {
                                            verifyJob = scope.launch {
                                                val verified = aiCoordinator.verifyDuplicatesWithPartialHash(dupGroups)
                                                verifiedDuplicates = verified
                                                verifyJob = null
                                            }
                                        }) { Text("Deep Verify") }
                                    }
                                }
                            }
                        }

                        if (dupGroups.isEmpty()) {
                            item {
                                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                                    Text(
                                        "No duplicate songs detected across your library.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        } else {
                            items(dupGroups.take(15), key = { "dup_${it.groupId}" }) { group ->
                                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${group.tracks.first().title} (${group.tracks.size} copies)", style = MaterialTheme.typography.titleSmall)
                                        Text("${group.matchKind} • ${group.confidenceLabel}", style = MaterialTheme.typography.labelSmall, color = accent)
                                        Text(group.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        if (report.playlistSuggestions.isNotEmpty()) {
                            item {
                                Text("Smart Playlist Grouping Ideas", style = MaterialTheme.typography.titleMedium)
                            }
                            items(report.playlistSuggestions, key = { "pls_${it.title}" }) { suggestion ->
                                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(suggestion.title, style = MaterialTheme.typography.titleSmall)
                                            Text(suggestion.rationale, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        OutlinedButton(onClick = {
                                            onSavePlaylist(suggestion.title, suggestion.tracks)
                                            onStatusMessage("Created playlist \"${suggestion.title}\"")
                                        }) {
                                            Text("Create")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(160.dp)) }
                }
            }

            MeowAiTab.DEVICE -> {
                LazyColumn(
                    flingBehavior = currentMeowFlingBehavior(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = accent)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(capability.tierLabel, style = MaterialTheme.typography.titleLarge)
                                }
                                Text(capability.summary, style = MaterialTheme.typography.bodyMedium)
                                Text(capability.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item {
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Privacy & Offline Guarantee", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "• Zero internet permission in AndroidManifest.xml\n" +
                                        "• Zero cloud AI SDKs, external endpoints, or model downloads\n" +
                                        "• Lazy initialization: AI engines allocate only when opened\n" +
                                        "• All metadata edits support Before/After preview & instant Undo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(160.dp)) }
                }
            }
        }
    }

    pendingProposals?.let { list ->
        AlertDialog(
            onDismissRequest = { pendingProposals = null },
            title = { Text("Confirm Offline Tag Update") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Apply ${list.size} metadata suggestion(s) inside Meow Melody's library database? Original audio files are untouched and you can undo anytime.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    list.take(3).forEach { p ->
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                                Text(p.originalTitle, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${p.beforeSummary} -> ${p.afterSummary}", style = MaterialTheme.typography.labelSmall, color = accent)
                            }
                        }
                    }
                    if (list.size > 3) {
                        Text("…plus ${list.size - 3} more track(s)", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val toApply = list
                    pendingProposals = null
                    scope.launch {
                        val snap = aiCoordinator.applyProposalsWithUndo(toApply)
                        undoSnapshot = snap
                        onStatusMessage(snap.description)
                    }
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { pendingProposals = null }) { Text("Cancel") }
            }
        )
    }

    playlistNamePrompt?.let { (defaultName, list) ->
        var plName by remember(defaultName) { mutableStateOf(defaultName) }
        AlertDialog(
            onDismissRequest = { playlistNamePrompt = null },
            title = { Text("Save as Playlist") },
            text = {
                OutlinedTextField(
                    value = plName,
                    onValueChange = { plName = it },
                    singleLine = true,
                    label = { Text("Playlist name") }
                )
            },
            confirmButton = {
                Button(enabled = plName.isNotBlank(), onClick = {
                    onSavePlaylist(plName.trim(), list)
                    onStatusMessage("Saved playlist \"${plName.trim()}\" (${list.size} tracks)")
                    playlistNamePrompt = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { playlistNamePrompt = null }) { Text("Cancel") }
            }
        )
    }
}
