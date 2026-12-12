package ro.festmesh.app.ui.friends

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import ro.festmesh.app.data.Member
import ro.festmesh.app.data.MyPosition
import ro.festmesh.app.data.Source
import ro.festmesh.app.ui.FestMeshDesign

private const val MetersPerDegree = 111_195.0
private const val MinimumSpanMeters = 80f
private val MapInset = 48.dp
private val MarkerLabelWidth = 96.dp
private val HeadingConeRadius = 56.dp

@Composable
internal fun FriendsMap(
    members: List<Member>,
    myPosition: MyPosition?,
    memberNames: Map<Int, String>,
    selectedId: Int?,
    onSelect: (Int) -> Unit,
    onFocusRequested: ((Int) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val validMembers = members.filter { validCoordinates(it.lat, it.lon) }
    val me = myPosition?.takeIf { validCoordinates(it.lat, it.lon) }
    val origin = me ?: validMembers.firstOrNull()?.let { MyPosition(it.lat, it.lon, null) }
    val markers = if (origin == null) emptyList() else validMembers.map { member ->
        MapMarker(
            member = member,
            name = memberName(member.mid, memberNames),
            position = MapPosition(projectLocation(member.lat, member.lon, origin), member.accuracyM),
        )
    }
    val ownPosition = me?.let { MapPosition(Offset.Zero, it.accuracyM) }
    val heading = if (me != null) rememberCompassHeading(me.lat, me.lon) else null
    val selected = markers.firstOrNull { it.member.mid == selectedId } ?: markers.firstOrNull()
    val unavailable = members.filterNot { validCoordinates(it.lat, it.lon) }
        .joinToString { memberName(it.mid, memberNames) }

    Column(verticalArrangement = Arrangement.spacedBy(FestMeshDesign.space12)) {
        if (markers.isNotEmpty() || ownPosition != null) {
            MapPanel(markers, ownPosition, heading, selected?.member?.mid, onSelect)
        }
        if (selected != null) {
            FriendRow(
                member = selected.member,
                name = selected.name,
                onFocusRequested = onFocusRequested,
            )
        } else {
            Text(
                text = stringResource(if (members.isEmpty()) R.string.no_friends else R.string.map_no_locations),
                modifier = Modifier.padding(vertical = FestMeshDesign.space16),
                color = colors.onSurfaceVariant,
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
private fun MapPanel(
    markers: List<MapMarker>,
    ownPosition: MapPosition?,
    heading: CompassHeading?,
    selectedId: Int?,
    onSelect: (Int) -> Unit,
) {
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
            val positions = markers.map { it.position } + listOfNotNull(ownPosition)
            val viewport = remember(positions, maxWidth, maxHeight) {
                fittedViewport(positions, maxWidth.value, maxHeight.value)
            }
            MapGrid(markers, ownPosition, heading, viewport, Modifier.matchParentSize())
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
            if (ownPosition != null) {
                Row(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(FestMeshDesign.space12),
                    horizontalArrangement = Arrangement.spacedBy(FestMeshDesign.space4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(8.dp)) { drawCircle(colors.onSurface) }
                    Text(
                        text = stringResource(
                            if (ownPosition.accuracyM == null) R.string.map_you_unknown_accuracy else R.string.map_you,
                        ),
                        color = colors.onSurface,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            markers.forEach { marker ->
                val point = viewport.place(marker.position.meters)
                val selected = marker.member.mid == selectedId
                MarkerButton(
                    marker = marker,
                    selected = selected,
                    onClick = { onSelect(marker.member.mid) },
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
private fun MapGrid(
    markers: List<MapMarker>,
    ownPosition: MapPosition?,
    heading: CompassHeading?,
    viewport: MapViewport,
    modifier: Modifier,
) {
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
        fun drawAccuracy(position: MapPosition, color: Color, dashed: Boolean = false) {
            val accuracy = position.accuracyM ?: return
            val point = viewport.place(position.meters)
            val centerPx = Offset(point.x.dp.toPx(), point.y.dp.toPx())
            val radius = (accuracy * viewport.dpPerMeter).dp.toPx()
            drawCircle(color.copy(alpha = FestMeshDesign.accentTint), radius, centerPx)
            drawCircle(
                color.copy(alpha = FestMeshDesign.accentBorder),
                radius,
                centerPx,
                style = Stroke(
                    width = lineWidth,
                    pathEffect = if (dashed) {
                        PathEffect.dashPathEffect(floatArrayOf(lineWidth * 4, lineWidth * 3))
                    } else {
                        null
                    },
                ),
            )
        }
        markers.forEach { marker ->
            val relayed = marker.member.source == Source.RELAY
            drawAccuracy(marker.position, if (relayed) colors.secondary else colors.primary, dashed = relayed)
        }
        ownPosition?.let { position ->
            drawAccuracy(position, colors.onSurface)
            val point = viewport.place(position.meters)
            val centerPx = Offset(point.x.dp.toPx(), point.y.dp.toPx())
            heading?.let { drawHeadingCone(centerPx, it, colors.primary) }
            drawCircle(colors.onSurface, 4.dp.toPx(), centerPx)
        }
    }
}

/**
 * Conul de orientare, ca pe Google Maps: harta e cu nordul în sus, iar în drawArc 0° = est și unghiurile
 * cresc în sensul acelor de ceas, deci nordul e la −90°. Mai larg când busola e necalibrată.
 */
private fun DrawScope.drawHeadingCone(centerPx: Offset, heading: CompassHeading, color: Color) {
    val radius = HeadingConeRadius.toPx()
    val halfAngle = if (heading.wide) 45f else 25f
    drawArc(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0f)),
            center = centerPx,
            radius = radius,
        ),
        startAngle = heading.degrees - 90f - halfAngle,
        sweepAngle = 2 * halfAngle,
        useCenter = true,
        topLeft = Offset(centerPx.x - radius, centerPx.y - radius),
        size = Size(radius * 2, radius * 2),
    )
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
    val relayed = marker.member.source == Source.RELAY
    val accent = if (relayed) colors.secondary else colors.primary
    val name = marker.name
    val description = if (relayed) stringResource(R.string.map_relay_marker, name) else name
    Column(modifier.width(MarkerLabelWidth), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(FestMeshDesign.touchTarget)
                .selectable(selected = selected, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.size(if (selected) FestMeshDesign.space12 else FestMeshDesign.space8),
                color = if (relayed && !selected) colors.surface else accent,
                shape = FestMeshDesign.pillShape,
                border = BorderStroke(FestMeshDesign.borderWidth, accent),
            ) {}
        }
        Surface(
            modifier = Modifier.offset(y = -FestMeshDesign.space12),
            color = if (selected) accent else colors.surface,
            contentColor = if (selected) colors.background else colors.onSurface,
            shape = FestMeshDesign.pillShape,
        ) {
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

private data class MapPosition(val meters: Offset, val accuracyM: Int?)

private data class MapMarker(val member: Member, val name: String, val position: MapPosition)

private data class MapViewport(
    val centerDp: Offset,
    val centerMeters: Offset,
    val dpPerMeter: Float,
    val gridMeters: Int,
) {
    fun place(meters: Offset): Offset = centerDp + (meters - centerMeters) * dpPerMeter
}

private fun validCoordinates(lat: Double, lon: Double): Boolean =
    lat in -90.0..90.0 && lon in -180.0..180.0

private fun projectLocation(lat: Double, lon: Double, origin: MyPosition): Offset {
    val longitudeScale = MetersPerDegree * cos(origin.lat * PI / 180)
    val longitudeDelta = (lon - origin.lon + 540) % 360 - 180
    return Offset(
        x = (longitudeDelta * longitudeScale).toFloat(),
        y = ((origin.lat - lat) * MetersPerDegree).toFloat(),
    )
}

private fun fittedViewport(positions: List<MapPosition>, width: Float, height: Float): MapViewport {
    val left = positions.minOf { it.meters.x - (it.accuracyM ?: 0) }
    val right = positions.maxOf { it.meters.x + (it.accuracyM ?: 0) }
    val top = positions.minOf { it.meters.y - (it.accuracyM ?: 0) }
    val bottom = positions.maxOf { it.meters.y + (it.accuracyM ?: 0) }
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
