package ro.festmesh.app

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import ro.festmesh.app.ui.FestMeshTheme
import ro.festmesh.app.ui.friends.DemoFriendsScreen
import ro.festmesh.app.ui.group.GroupScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            FestMeshTheme {
                FestMeshDemo()
            }
        }
    }
}

@Composable
private fun FestMeshDemo() {
    var showFriends by rememberSaveable { mutableStateOf(false) }
    val groupScreenState = rememberSaveableStateHolder()

    BackHandler(enabled = showFriends) { showFriends = false }
    if (showFriends) {
        DemoFriendsScreen()
    } else {
        groupScreenState.SaveableStateProvider("group") {
            GroupScreen(onOpenFriends = { showFriends = true })
        }
    }
}
