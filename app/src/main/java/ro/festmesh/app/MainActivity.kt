package ro.festmesh.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ro.festmesh.app.ui.FestMeshTheme
import ro.festmesh.app.ui.friends.FakeFriends
import ro.festmesh.app.ui.friends.FriendsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            FestMeshTheme {
                FriendsScreen(friends = FakeFriends.members, demoMode = true)
            }
        }
    }
}
