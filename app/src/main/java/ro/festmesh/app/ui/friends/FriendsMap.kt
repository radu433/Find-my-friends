package ro.festmesh.app.ui.friends

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import ro.festmesh.app.R
import ro.festmesh.app.ui.FestMeshDesign

private const val MetersPerDegree = 111_195.0
private const val RelayRadiusMeters = 10f
private const val MinimumSpanMeters = 80f
private val MapInset = 48.dp
private val MarkerLabelWidth = 96.dp

@Composable
internal fun FriendsMap(
    friends: List<FriendUiState>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    focusedFriendId: String?,
    onFocusRequested: ((String) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val locations = remember(friends) { projectLocations(friends) }
    val selected = locations.firstOrNull { it.friend.id == selectedId } ?: locations.firstOrNull()
    val mappedIds = locations.mapTo(hashSetOf()) { it.friend.id }
    val unavailable = friends.filterNot { it.id in mappedIds }.joinToString { it.name }

    Column(verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space12)) {
        if (selected == null) {
            Text(
                text = stringResource(if (friends.isEmpty()) R.string.no_friends else R.string.map_no_locations),
                modifier = Modifier.padding(vertical = FestMeshDesign.space16),
                color = colors.onSurfaceVariant,
            )
        } else {
            MapPanel(locations, selected.friend.id, onSelect)
            FriendRow(
                friend = selected.friend,
                focusActive = selected.friend.id == focusedFriendId,
                onFocusRequested = onFocusRequested,
            )
        }
        if (unavailable.isNotEmpty()) {
            Text(
                text = stringResource(R.string.map_unavailable_friends, unavailable),
                modifier = Modifier.padding(horizontal = FestMeshDesign.space4),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MapPanel(markers: List<MapMarker>, selectedId: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(FestMeshDesign.borderWidth, colors.outlineVariant),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).aspectRatio(1f),
        ) {
            val viewport = remember(markers, maxWidth, maxHeight) {
                fittedViewport(markers, maxWidth.value, maxHeight.value)
            }
            MapGrid(markers, viewport, Modifier.matchParentSize())
            Text(
                text = stringResource(R.string.schematic_map),
                modifier = Modifier.align(Alignment.TopStart).padding(FestMeshDesign.space12),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
            val north = stringResource(R.string.map_north)
            Text(
                text = stringResource(R.string.map_north_short),
                modifier = Modifier.align(Alignment.TopEnd).padding(FestMeshDesign.space12)
                    .clearAndSetSemantics { contentDescription = north },
                color = colors.onSurface,
                style = MaterialTheme.typography.labelLarge,
            )
            MapScale(viewport, Modifier.align(Alignment.BottomStart).padding(FestMeshDesign.space12))
            markers.forEach { marker ->
                val point = viewport.place(marker.meters)
                val selected = marker.friend.id == selectedId
                MarkerButton(
                    marker = marker,
                    selected = selected,
                    onClick = { onSelect(marker.friend.id) },
                    modifier = Modifier.absoluteOffset(
                        x = point.x.dp - MarkerLabelWidth / 2,
                        y = point.y.dp - FestMeshDesign.touchTarget / 2,
                    ).zIndex(if (selected) 1f else 0f),
                )
            }
        }
    }
}

@Composable
private fun MapGrid(markers: List<MapMarker>, viewport: MapViewport, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        drawRect(Brush.radialGradient(listOf(colors.primary.copy(alpha = FestMeshDesign.accentTint), Color.Transparent)))
        val lineWidth = FestMeshDesign.borderWidth.toPx()
        val step = (viewport.gridMeters * viewport.dpPerMeter).dp.toPx()
        val columns = ceil(center.x / step).toInt()
        val rows = ceil(center.y / step).toInt()
        for (index in -columns..columns) {
            val x = center.x + index * step
            drawLine(colors.outlineVariant, Offset(x, 0f), Offset(x, size.height), lineWidth)
        }
        for (index in -rows..rows) {
            val y = center.y + index * step
            drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), lineWidth)
        }
        markers.filter { it.relayed }.forEach { marker ->
            val point = viewport.place(marker.meters)
            val center = Offset(point.x.dp.toPx(), point.y.dp.toPx())
            val radius = (RelayRadiusMeters * viewport.dpPerMeter).dp.toPx()
            drawCircle(colors.secondary.copy(alpha = FestMeshDesign.accentTint), radius, center)
            drawCircle(
                colors.secondary.copy(alpha = FestMeshDesign.accentBorder),
                radius,
                center,
                style = Stroke(
                    width = lineWidth,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(lineWidth * 4, lineWidth * 3)),
                ),
            )
        }
    }
}

@Composable
private fun MapScale(viewport: MapViewport, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space4)) {
        Text(
            text = stringResource(R.string.distance_meters, viewport.gridMeters),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
        Canvas(Modifier.size((viewport.gridMeters * viewport.dpPerMeter).dp, FestMeshDesign.space4)) {
            val stroke = FestMeshDesign.borderWidth.toPx()
            drawLine(colors.onSurfaceVariant, Offset(0f, size.height), Offset(size.width, size.height), stroke)
            drawLine(colors.onSurfaceVariant, Offset.Zero, Offset(0f, size.height), stroke)
            drawLine(colors.onSurfaceVariant, Offset(size.width, 0f), Offset(size.width, size.height), stroke)
        }
    }
}

@Composable
private fun MarkerButton(marker: MapMarker, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val accent = if (marker.relayed) colors.secondary else colors.primary
    val name = marker.friend.name
    val description = if (marker.relayed) stringResource(R.string.map_relay_marker, name) else name
    Column(modifier.width(MarkerLabelWidth), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(FestMeshDesign.touchTarget)
                .selectable(selected = selected, role = Role.Button, onClick = onClick)
                .clearAndSetSemantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.size(FestMeshDesign.space32),
                color = if (selected) accent else colors.surface,
                contentColor = if (selected) colors.background else colors.onSurface,
                shape = FestMeshDesign.pillShape,
                border = BorderStroke(FestMeshDesign.borderWidth, accent),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = name.take(1).uppercase(), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        Surface(color = colors.surface, shape = FestMeshDesign.pillShape) {
            Text(
                text = name,
                modifier = Modifier.padding(horizontal = FestMeshDesign.space8, vertical = FestMeshDesign.space4)
                    .clearAndSetSemantics {},
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

private data class MapMarker(val friend: FriendUiState, val meters: Offset, val relayed: Boolean)

private data class MapViewport(
    val centerDp: Offset,
    val centerMeters: Offset,
    val dpPerMeter: Float,
    val gridMeters: Int,
) {
    fun place(meters: Offset): Offset = centerDp + (meters - centerMeters) * dpPerMeter
}

private fun projectLocations(friends: List<FriendUiState>): List<MapMarker> {
    val located = friends.mapNotNull { friend ->
        friend.location
            ?.takeIf { it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 }
            ?.let { friend to it }
    }
    val origin = located.firstOrNull()?.second ?: return emptyList()
    val longitudeScale = MetersPerDegree * cos(origin.latitude * PI / 180)
    return located.map { (friend, location) ->
        val longitudeDelta = (location.longitude - origin.longitude + 540) % 360 - 180
        MapMarker(
            friend = friend,
            meters = Offset(
                x = (longitudeDelta * longitudeScale).toFloat(),
                y = ((origin.latitude - location.latitude) * MetersPerDegree).toFloat(),
            ),
            relayed = location.source == LocationSource.Relay,
        )
    }
}

private fun fittedViewport(markers: List<MapMarker>, width: Float, height: Float): MapViewport {
    val left = markers.minOf { it.meters.x }
    val right = markers.maxOf { it.meters.x }
    val top = markers.minOf { it.meters.y }
    val bottom = markers.maxOf { it.meters.y }
    val usableWidth = (width - 2 * MapInset.value).coerceAtLeast(1f)
    val usableHeight = (height - 2 * MapInset.value).coerceAtLeast(1f)
    val scale = minOf(
        usableWidth / (right - left).coerceAtLeast(MinimumSpanMeters),
        usableHeight / (bottom - top).coerceAtLeast(MinimumSpanMeters),
    )
    val targetStep = width / scale / 5
    val magnitude = 10f.pow(floor(log10(targetStep.coerceAtLeast(1f))))
    val grid = listOf(1, 2, 5).last { it == 1 || it * magnitude <= targetStep }
    return MapViewport(
        centerDp = Offset(width / 2, height / 2),
        centerMeters = Offset((left + right) / 2, (top + bottom) / 2),
        dpPerMeter = scale,
        gridMeters = (grid * magnitude).toInt(),
    )
}
