package ro.festmesh.app

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import ro.festmesh.app.ui.FestMeshTheme
import ro.festmesh.app.ui.friends.FriendsRoute
import ro.festmesh.app.ui.group.GroupScreen
import ro.festmesh.app.ui.startup.StartupPermissionsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            FestMeshTheme {
                FestMeshDemo(this)
            }
        }
    }
}

private enum class FriendsMode { Live, Demo }

@Composable
private fun FestMeshDemo(activity: ComponentActivity) {
    val startupPreferences = remember(activity) {
        activity.getSharedPreferences("startup", Context.MODE_PRIVATE)
    }
    var onboardingCompleted by rememberSaveable {
        mutableStateOf(startupPreferences.getBoolean("onboarding_completed", false))
    }
    var showPermissions by rememberSaveable { mutableStateOf(!onboardingCompleted) }
    var friendsMode by rememberSaveable { mutableStateOf<FriendsMode?>(null) }
    val groupScreenState = rememberSaveableStateHolder()

    BackHandler(enabled = friendsMode != null && !showPermissions) { friendsMode = null }
    BackHandler(enabled = showPermissions && onboardingCompleted) { showPermissions = false }
    when {
        showPermissions -> StartupPermissionsScreen(
            activity = activity,
            firstLaunch = !onboardingCompleted,
            onContinue = {
                if (!onboardingCompleted) {
                    startupPreferences.edit { putBoolean("onboarding_completed", true) }
                    onboardingCompleted = true
                }
                showPermissions = false
            },
        )
        friendsMode != null -> FriendsRoute(demoRequested = friendsMode == FriendsMode.Demo)
        else -> groupScreenState.SaveableStateProvider("group") {
            GroupScreen(
                onOpenFriends = { friendsMode = FriendsMode.Live },
                onOpenDemo = { friendsMode = FriendsMode.Demo },
                onOpenPermissions = { showPermissions = true },
            )
        }
    }
}
