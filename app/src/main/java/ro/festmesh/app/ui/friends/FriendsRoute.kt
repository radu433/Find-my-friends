package ro.festmesh.app.ui.friends

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ro.festmesh.app.data.DataSource
import ro.festmesh.app.data.FriendsViewModel

@Composable
internal fun FriendsRoute(demoRequested: Boolean) {
    val demoMode = demoRequested || DataSource.isDemo(LocalContext.current)
    val model: FriendsViewModel = viewModel(
        key = if (demoMode) "friends-demo" else "friends-live",
        factory = if (demoMode) FriendsViewModel.DemoFactory else FriendsViewModel.Factory,
    )
    val members by model.members.collectAsStateWithLifecycle()
    val myPosition by model.myPosition.collectAsStateWithLifecycle()
    val status by model.status.collectAsStateWithLifecycle()
    FriendsScreen(
        members = members,
        myPosition = myPosition,
        demoMode = demoMode,
        memberNames = if (demoMode) DemoMemberNames else emptyMap(),
        onFocusRequested = if (status.running) model::focus else null,
        linkStatus = status.takeUnless { demoMode },
        onToggleUpdates = if (status.running) model::stop else model::start,
    )
}

private val DemoMemberNames = mapOf(
    0x1A2B3C4D to "Ana",
    0x5E6F7081 to "Vlad",
    0x92A3B4C5.toInt() to "Ioana",
    0xD6E7F809.toInt() to "Mara",
)
