package ro.festmesh.app.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import ro.festmesh.app.runtime.MeshEngine
import ro.festmesh.app.runtime.MeshRuntime

/**
 * Datele reale pentru ecrane: un adaptor peste MeshEngine (ciclul BLE -> gateway, o instanta pe proces).
 * Etapa A: ciclul merge cat traieste ecranul (ViewModel-ul).
 */
class RealFriendsRepository(
    context: Context,
    scope: CoroutineScope,
    autoStart: Boolean = true,
) : FriendsRepository {

    companion object {
        /** Permisiunile de cerut la rulare (ecranul de permisiuni A2). */
        fun requiredPermissions(): Array<String> = MeshEngine.requiredPermissions()
    }

    private val engine = MeshRuntime.engine(context)
    private val ui = Handler(Looper.getMainLooper())

    override val members: StateFlow<List<Member>> = engine.members
    override val status: StateFlow<LinkStatus> = engine.status
    override val myPosition: StateFlow<MyPosition?> = engine.myPosition

    init {
        // viewModelScope anulat (ViewModel distrus) -> oprim ciclul: scanare, conexiune, locatie
        scope.coroutineContext[Job]?.invokeOnCompletion { ui.post { engine.stop() } }
        if (autoStart) ui.post { engine.start() }
    }

    override fun start() = engine.start()
    override fun stop() = engine.stop()
    override fun focus(mid: Int) = engine.focus(mid)
}
