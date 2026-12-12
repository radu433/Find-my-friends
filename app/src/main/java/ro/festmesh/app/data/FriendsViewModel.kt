package ro.festmesh.app.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Expune catre ecrane datele din [FriendsRepository].
 * Primeste o functie care construieste repository-ul pe viewModelScope,
 * ca repository-ul sa se opreasca odata cu ViewModel-ul.
 */
class FriendsViewModel(
    createRepository: (CoroutineScope) -> FriendsRepository,
) : ViewModel() {

    private val repository: FriendsRepository = createRepository(viewModelScope)

    val members: StateFlow<List<Member>> = repository.members
    val status: StateFlow<LinkStatus> = repository.status
    val myPosition: StateFlow<MyPosition?> = repository.myPosition

    fun start() = repository.start()
    fun stop() = repository.stop()
    fun focus(mid: Int) = repository.focus(mid)

    companion object {
        /**
         * Implicit RealFriendsRepository (BLE + gateway-uri); FakeFriendsRepository cand comutatorul „date demo”
         * e pornit sau dispozitivul nu are BLE. Vezi [DataSource].
         */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                FriendsViewModel { scope -> DataSource.createRepository(app, scope) }
            }
        }

        /** Mereu date false (preview-uri, teste de UI), indiferent de comutator. */
        val DemoFactory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                FriendsViewModel { scope -> FakeFriendsRepository(scope) }
            }
        }
    }
}
