package ro.festmesh.app.ui.friends

data class FriendUiState(
    val id: String,
    val name: String,
    val location: FriendLocation?,
)

data class FriendLocation(
    val latitude: Double,
    val longitude: Double,
    val distanceMeters: Int,
    val ageSeconds: Int,
    val source: LocationSource,
)

enum class LocationSource {
    Direct,
    Relay,
}
