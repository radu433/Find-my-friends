package ro.festmesh.app.ui.friends

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

private const val FocusDurationMillis = 120_000L
private const val FocusRefreshMillis = 4_000L
private const val MillisPerSecond = 1_000L

@Composable
internal fun DemoFriendsScreen() {
    val members = FakeFriends.members
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var focusedFriendId by rememberSaveable { mutableStateOf<String?>(null) }
    var focusStartedAt by rememberSaveable { mutableLongStateOf(0L) }
    var lastUpdates by rememberSaveable {
        mutableStateOf(LongArray(members.size) { index ->
            now - (members[index].location?.ageSeconds ?: 0) * MillisPerSecond
        })
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(MillisPerSecond)
            now = SystemClock.elapsedRealtime()
            val id = focusedFriendId ?: continue
            val elapsed = now - focusStartedAt
            if (elapsed >= FocusDurationMillis) {
                focusedFriendId = null
                continue
            }
            val index = members.indexOfFirst { it.id == id && it.location != null }
            if (index >= 0 && elapsed >= FocusRefreshMillis) {
                val latestUpdate = focusStartedAt + elapsed / FocusRefreshMillis * FocusRefreshMillis
                if (latestUpdate > lastUpdates[index]) {
                    lastUpdates = lastUpdates.copyOf().apply { this[index] = latestUpdate }
                }
            }
        }
    }

    val friends = members.mapIndexed { index, friend ->
        val location = friend.location ?: return@mapIndexed friend
        val age = ((now - lastUpdates[index]).coerceAtLeast(0) / MillisPerSecond).toInt()
        friend.copy(location = location.copy(ageSeconds = age))
    }
    FriendsScreen(
        friends = friends,
        demoMode = true,
        focusedFriendId = focusedFriendId,
        onFocusRequested = { id ->
            focusStartedAt = SystemClock.elapsedRealtime()
            focusedFriendId = id
        },
    )
}
