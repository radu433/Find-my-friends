package ro.festmesh.app.ui.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ro.festmesh.app.R
import ro.festmesh.app.ui.FestMeshTheme

@Composable
fun FriendsScreen(
    friends: List<FriendUiState>,
    modifier: Modifier = Modifier,
    demoMode: Boolean = false,
    onFriendSelected: ((String) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier.fillMaxSize(), color = colors.background) {
        LazyColumn(
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = colors.primary,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(R.string.friends_title),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (demoMode) {
                        Text(
                            text = stringResource(R.string.demo_data),
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (friends.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_friends),
                        modifier = Modifier.padding(vertical = 20.dp),
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            items(friends, key = { it.id }) { friend ->
                FriendRow(friend, onFriendSelected)
            }
        }
    }
}

@Composable
private fun FriendRow(friend: FriendUiState, onFriendSelected: ((String) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val location = friend.location
    val rowModifier = if (onFriendSelected == null) {
        Modifier
    } else {
        Modifier.clickable { onFriendSelected(friend.id) }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().border(1.dp, colors.outlineVariant, shape),
        shape = shape,
        color = colors.surface,
    ) {
        Row(
            modifier = rowModifier.padding(horizontal = 16.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier.size(44.dp).background(colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = friend.name.take(1).uppercase(),
                    color = colors.onPrimaryContainer,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(text = friend.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (location == null) {
                        stringResource(R.string.location_unavailable)
                    } else {
                        stringResource(R.string.updated_seconds_ago, location.ageSeconds)
                    },
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (location?.source == LocationSource.Relay) {
                    Surface(shape = CircleShape, color = colors.secondaryContainer) {
                        Text(
                            text = stringResource(R.string.relay_label),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            color = colors.onSecondaryContainer,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            if (location != null) {
                Text(
                    text = stringResource(R.string.distance_meters, location.distanceMeters),
                    color = colors.primary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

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
