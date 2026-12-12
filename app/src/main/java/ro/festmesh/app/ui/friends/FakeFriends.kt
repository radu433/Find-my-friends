package ro.festmesh.app.ui.friends

internal object FakeFriends {
    val members = listOf(
        FriendUiState(
            id = "ana",
            name = "Ana",
            location = FriendLocation(
                latitude = 44.42699,
                longitude = 26.10255,
                distanceMeters = 24,
                ageSeconds = 6,
                source = LocationSource.Direct,
            ),
        ),
        FriendUiState(
            id = "vlad",
            name = "Vlad",
            location = FriendLocation(
                latitude = 44.42739,
                longitude = 26.10313,
                distanceMeters = 85,
                ageSeconds = 45,
                source = LocationSource.Relay,
            ),
        ),
        FriendUiState(id = "ioana", name = "Ioana", location = null),
    )
}
