package ro.festmesh.app.ui.friends

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ro.festmesh.app.data.FriendsViewModel

@Composable
internal fun DemoFriendsScreen() {
    val model: FriendsViewModel = viewModel(factory = FriendsViewModel.Factory)
    // La fiecare intrare pe ecran: porneste ciclul (si serviciul) daca a fost oprit cu STOP din notificare.
    // ViewModel-ul supravietuieste iesirii de pe ecran, deci pornirea lui automata nu se repeta. start() e idempotent.
    LaunchedEffect(Unit) { model.start() }
    val members by model.members.collectAsStateWithLifecycle()
    val myPosition by model.myPosition.collectAsStateWithLifecycle()
    FriendsScreen(
        members = members,
        myPosition = myPosition,
        demoMode = true,
        memberNames = DemoMemberNames,
        onFocusRequested = model::focus,
    )
}

private val DemoMemberNames = mapOf(
    0x1A2B3C4D to "Ana",
    0x5E6F7081 to "Vlad",
    0x92A3B4C5.toInt() to "Ioana",
    0xD6E7F809.toInt() to "Mara",
)
