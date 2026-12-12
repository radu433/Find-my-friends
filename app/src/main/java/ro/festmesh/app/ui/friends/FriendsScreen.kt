package ro.festmesh.app.ui.friends

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import ro.festmesh.app.R
import ro.festmesh.app.ui.FestMeshDesign
import ro.festmesh.app.ui.FestMeshTheme

@Composable
fun FriendsScreen(
    friends: List<FriendUiState>,
    modifier: Modifier = Modifier,
    demoMode: Boolean = false,
    onFriendSelected: ((String) -> Unit)? = null,
    focusedFriendId: String? = null,
    onFocusRequested: ((String) -> Unit)? = null,
) {
    var showMap by rememberSaveable { mutableStateOf(false) }
    var mapSelection by rememberSaveable { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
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
            item {
                FriendsViewSelector(showMap = showMap, onSelect = { showMap = it })
            }
            if (showMap) {
                item {
                    FriendsMap(
                        friends = friends,
                        selectedId = mapSelection,
                        focusedFriendId = focusedFriendId,
                        onFocusRequested = onFocusRequested,
                        onSelect = { id ->
                            mapSelection = id
                            onFriendSelected?.invoke(id)
                        },
                    )
                }
            } else if (friends.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_friends),
                        modifier = Modifier.padding(vertical = FestMeshDesign.space16),
                        color = colors.onSurfaceVariant,
                    )
                }
            } else {
                items(friends, key = { it.id }) { friend ->
                    FriendRow(
                        friend = friend,
                        onFriendSelected = onFriendSelected,
                        focusActive = friend.id == focusedFriendId,
                        onFocusRequested = onFocusRequested,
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
    friend: FriendUiState,
    onFriendSelected: ((String) -> Unit)? = null,
    focusActive: Boolean = false,
    onFocusRequested: ((String) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val location = friend.location
    val accent = when (location?.source) {
        LocationSource.Direct -> colors.primary
        LocationSource.Relay -> colors.secondary
        null -> colors.outline
    }
    val rowModifier = if (onFriendSelected == null) {
        Modifier
    } else {
        Modifier.clickable { onFriendSelected(friend.id) }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(FestMeshDesign.borderWidth, colors.outlineVariant),
    ) {
        Row(
            modifier = rowModifier.padding(FestMeshDesign.space16),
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
                    text = friend.name.take(1).uppercase(),
                    color = if (location?.source == LocationSource.Direct) accent else colors.onSurface,
                    style = type.titleMedium,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space4),
            ) {
                Text(text = friend.name, style = type.titleMedium)
                Text(
                    text = if (location == null) {
                        stringResource(R.string.location_unavailable)
                    } else {
                        stringResource(R.string.updated_seconds_ago, location.ageSeconds)
                    },
                    color = colors.onSurfaceVariant,
                    style = type.bodyMedium,
                )
                if (location?.source == LocationSource.Relay) {
                    StatusPill(label = stringResource(R.string.relay_label), accent = colors.secondary)
                }
            }
            if (location != null || focusActive || onFocusRequested != null) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space4),
                ) {
                    if (location != null) {
                        Text(
                            text = stringResource(R.string.distance_meters, location.distanceMeters),
                            color = if (location.source == LocationSource.Direct) colors.primary else colors.onSurface,
                            style = type.headlineSmall,
                        )
                    }
                    if (focusActive) {
                        val description = stringResource(R.string.focus_active_description, friend.name)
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
                        FocusButton(friend.name) { onFocusRequested(friend.id) }
                    }
                }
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

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun FriendsPreview() {
    FestMeshTheme { FriendsScreen(friends = FakeFriends.members, demoMode = true) }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun EmptyFriendsPreview() {
    FestMeshTheme { FriendsScreen(friends = emptyList()) }
}
