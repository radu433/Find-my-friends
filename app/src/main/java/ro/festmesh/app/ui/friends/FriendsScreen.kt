package ro.festmesh.app.ui.friends

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import kotlin.math.roundToInt
import ro.festmesh.app.R
import ro.festmesh.app.data.LinkStatus
import ro.festmesh.app.data.Member
import ro.festmesh.app.data.MyPosition
import ro.festmesh.app.data.Source
import ro.festmesh.app.ui.FestMeshDesign
import ro.festmesh.app.ui.FestMeshTheme

@Composable
fun FriendsScreen(
    members: List<Member>,
    myPosition: MyPosition?,
    modifier: Modifier = Modifier,
    demoMode: Boolean = false,
    memberNames: Map<Int, String> = emptyMap(),
    onFocusRequested: ((Int) -> Unit)? = null,
    linkStatus: LinkStatus? = null,
    onToggleUpdates: (() -> Unit)? = null,
) {
    var showMap by rememberSaveable { mutableStateOf(false) }
    var mapSelection by rememberSaveable { mutableStateOf<Int?>(null) }
    val colors = MaterialTheme.colorScheme
    val visibleMembers = if (linkStatus?.running == false) {
        members.map { if (it.inFocus) it.copy(inFocus = false) else it }
    } else {
        members
    }
    Surface(modifier = modifier.fillMaxSize(), color = colors.background) {
        LazyColumn(
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(
                start = FestMeshDesign.space24,
                top = FestMeshDesign.space16,
                end = FestMeshDesign.space24,
                bottom = FestMeshDesign.space32,
            ),
            verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space12),
        ) {
            item {
                FriendsHeader(demoMode)
            }
            if (linkStatus != null) {
                item {
                    FriendsLinkStatus(linkStatus, onToggleUpdates)
                }
            }
            item {
                FriendsViewSelector(showMap = showMap, onSelect = { showMap = it })
            }
            if (showMap) {
                item {
                    FriendsMap(
                        members = visibleMembers,
                        myPosition = myPosition,
                        memberNames = memberNames,
                        selectedId = mapSelection,
                        onFocusRequested = onFocusRequested,
                        onSelect = { mapSelection = it },
                    )
                }
            } else if (visibleMembers.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_friends),
                        modifier = Modifier.padding(vertical = FestMeshDesign.space16),
                        color = colors.onSurfaceVariant,
                    )
                }
            } else {
                items(visibleMembers, key = { it.mid }) { member ->
                    FriendRow(
                        member = member,
                        name = memberName(member.mid, memberNames),
                        onFocusRequested = onFocusRequested,
                    )
                }
            }
        }
    }
}

@Composable
private fun FriendsLinkStatus(status: LinkStatus, onToggleUpdates: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val error = status.lastError.takeIf { status.running }
    val message = when {
        !status.running -> stringResource(R.string.friends_updates_stopped)
        error != null -> error
        status.gateway != null -> stringResource(R.string.friends_gateway_connected, status.gateway)
        else -> stringResource(R.string.friends_gateway_searching)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(FestMeshDesign.borderWidth, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(FestMeshDesign.space12),
            verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space4),
        ) {
            Text(
                text = message,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (error == null) colors.onSurface else colors.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (status.running && status.focusActive) {
                Text(
                    text = stringResource(R.string.friends_fast_updates),
                    color = colors.primary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (onToggleUpdates != null) {
                TextButton(onClick = onToggleUpdates) {
                    Text(
                        stringResource(
                            if (status.running) R.string.friends_updates_stop else R.string.friends_updates_start,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun FriendsViewSelector(showMap: Boolean, onSelect: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceVariant,
        border = BorderStroke(FestMeshDesign.borderWidth, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier.selectableGroup().padding(FestMeshDesign.space4),
            horizontalArrangement = Arrangement.spacedBy(FestMeshDesign.space4),
        ) {
            ViewTab(stringResource(R.string.friends_list), !showMap, Modifier.weight(1f)) { onSelect(false) }
            ViewTab(stringResource(R.string.friends_map), showMap, Modifier.weight(1f)) { onSelect(true) }
        }
    }
}

@Composable
private fun ViewTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.primary else colors.surfaceVariant,
        contentColor = if (selected) colors.onPrimary else colors.onSurface,
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = FestMeshDesign.touchTarget)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .padding(FestMeshDesign.space12),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = label, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun FriendsHeader(demoMode: Boolean) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(colors.primary.copy(alpha = FestMeshDesign.greenGlow), Color.Transparent),
                        center = Offset(size.width * 0.8f, size.height * 0.46f),
                        radius = minOf(size.width * 0.2f, size.height * 0.46f),
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(colors.secondary.copy(alpha = FestMeshDesign.pinkGlow), Color.Transparent),
                        center = Offset(size.width * 0.73f, size.height * 0.72f),
                        radius = minOf(size.width * 0.27f, size.height * 0.28f),
                    ),
                )
                for (line in 0..3) {
                    val shift = line * FestMeshDesign.space12.toPx()
                    val start = Offset(size.width * 0.69f + shift, size.height * 0.77f)
                    val end = Offset(size.width * 0.87f + shift, size.height * 0.31f)
                    drawLine(
                        brush = Brush.linearGradient(
                            listOf(
                                colors.secondary.copy(alpha = FestMeshDesign.pinkTrace),
                                colors.primary.copy(alpha = FestMeshDesign.greenTrace),
                            ),
                            start = start,
                            end = end,
                        ),
                        start = start,
                        end = end,
                        strokeWidth = FestMeshDesign.borderWidth.toPx(),
                    )
                }
                val borderWidth = FestMeshDesign.borderWidth.toPx()
                val borderY = size.height - borderWidth / 2
                drawLine(
                    brush = Brush.horizontalGradient(listOf(colors.primary, colors.outlineVariant, Color.Transparent)),
                    start = Offset(0f, borderY),
                    end = Offset(size.width, borderY),
                    strokeWidth = borderWidth,
                )
            }
            .padding(top = FestMeshDesign.space12, bottom = FestMeshDesign.space24),
        verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space12),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name).uppercase(),
                color = colors.primary,
                style = type.labelLarge,
            )
            if (demoMode) {
                StatusPill(label = stringResource(R.string.demo_data))
            }
        }
        Text(
            text = stringResource(R.string.friends_title).uppercase(),
            modifier = Modifier.semantics { heading() },
            style = type.displaySmall,
        )
    }
}

@Composable
private fun StatusPill(label: String, accent: Color? = null, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = FestMeshDesign.pillShape,
        color = if (accent == null) colors.surfaceVariant else tint(accent, colors.surface),
        border = BorderStroke(
            FestMeshDesign.borderWidth,
            accent?.copy(alpha = FestMeshDesign.accentBorder) ?: colors.outlineVariant,
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = FestMeshDesign.space8, vertical = FestMeshDesign.space4),
            color = if (accent == null) colors.onSurfaceVariant else colors.onSurface,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
internal fun FriendRow(
    member: Member,
    name: String,
    onFocusRequested: ((Int) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val accent = when (member.source) {
        Source.DIRECT -> colors.primary
        Source.RELAY -> colors.secondary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(FestMeshDesign.borderWidth, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(FestMeshDesign.space16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FestMeshDesign.space16),
        ) {
            Box(
                modifier = Modifier
                    .size(FestMeshDesign.avatarSize)
                    .background(tint(accent, colors.surfaceVariant), FestMeshDesign.pillShape)
                    .border(
                        FestMeshDesign.borderWidth,
                        accent.copy(alpha = FestMeshDesign.accentBorder),
                        FestMeshDesign.pillShape,
                    )
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = name.take(1).uppercase(),
                    color = accent,
                    style = type.titleMedium,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space4),
            ) {
                Text(text = name, style = type.titleMedium)
                member.distanceM?.let { distance ->
                    val uncertainty = member.uncertaintyM
                    Text(
                        text = when {
                            uncertainty == null ->
                                stringResource(R.string.distance_unknown_uncertainty, distance.roundToInt())
                            distance <= uncertainty ->
                                stringResource(R.string.distance_nearby, uncertainty)
                            else ->
                                stringResource(R.string.distance_with_uncertainty, distance.roundToInt(), uncertainty)
                        },
                        color = accent,
                        style = type.titleSmall,
                    )
                }
                Text(
                    text = stringResource(R.string.updated_seconds_ago, member.ageSec),
                    color = colors.onSurfaceVariant,
                    style = type.bodyMedium,
                )
                if (member.source == Source.RELAY) {
                    val accuracy = member.accuracyM
                    val label = if (accuracy == null) {
                        stringResource(R.string.relay_unknown_accuracy)
                    } else {
                        stringResource(R.string.relay_label, accuracy)
                    }
                    StatusPill(label = label, accent = accent)
                } else if (member.accuracyM == null) {
                    StatusPill(label = stringResource(R.string.unknown_accuracy))
                }
            }
            if (member.inFocus) {
                val description = stringResource(R.string.focus_active_description, name)
                Box(
                    modifier = Modifier.heightIn(min = FestMeshDesign.touchTarget),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    StatusPill(
                        label = stringResource(R.string.focus_active),
                        accent = colors.primary,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
                    )
                }
            } else if (onFocusRequested != null) {
                FocusButton(name) { onFocusRequested(member.mid) }
            }
        }
    }
}

@Composable
private fun FocusButton(friendName: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.focus_action_description, friendName)
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = description },
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(FestMeshDesign.borderWidth, colors.primary.copy(alpha = FestMeshDesign.accentBorder)),
        contentPadding = PaddingValues(horizontal = FestMeshDesign.space12, vertical = FestMeshDesign.space8),
    ) {
        Text(text = stringResource(R.string.focus_action), style = MaterialTheme.typography.labelMedium)
    }
}

private fun tint(accent: Color, surface: Color): Color =
    accent.copy(alpha = FestMeshDesign.accentTint).compositeOver(surface)

internal fun memberName(mid: Int, names: Map<Int, String>): String =
    names[mid] ?: mid.toUInt().toString(16).uppercase().padStart(8, '0')

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun EmptyFriendsPreview() {
    FestMeshTheme { FriendsScreen(members = emptyList(), myPosition = null) }
}
