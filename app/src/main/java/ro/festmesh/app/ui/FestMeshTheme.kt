package ro.festmesh.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FestMeshColors = darkColorScheme(
    primary = Color(0xFFD8FB83),
    onPrimary = Color(0xFF202C04),
    primaryContainer = Color(0xFF29391D),
    onPrimaryContainer = Color(0xFFD8FB83),
    secondaryContainer = Color(0xFF3B301C),
    onSecondaryContainer = Color(0xFFF9D998),
    background = Color(0xFF111510),
    onBackground = Color(0xFFF3F5EC),
    surface = Color(0xFF1B2219),
    onSurface = Color(0xFFF3F5EC),
    surfaceVariant = Color(0xFF2C3428),
    onSurfaceVariant = Color(0xFFBCC7B4),
    outlineVariant = Color(0xFF333D30),
)

@Composable
fun FestMeshTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FestMeshColors, content = content)
}
