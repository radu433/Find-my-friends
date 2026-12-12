package ro.festmesh.app.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import ro.festmesh.app.runtime.FestMeshService
import ro.festmesh.app.runtime.MeshEngine
import ro.festmesh.app.runtime.MeshRuntime

/**
 * Datele reale pentru ecrane: un adaptor peste MeshEngine (ciclul BLE -> gateway, o instanta pe proces).
 *
 * Etapa B: start() porneste ciclul ca serviciu din prim-plan (FestMeshService), care merge si cu ecranul stins
 * sau aplicatia inchisa, pana la stop() sau STOP din notificare. Daca serviciul nu poate porni (lipsesc permisiunile),
 * ciclul merge cat e deschisa aplicatia (ca in etapa A), iar la 5 s se reincearca serviciul.
 */
class RealFriendsRepository(
    context: Context,
    scope: CoroutineScope,
    autoStart: Boolean = true,
) : FriendsRepository {

    companion object {
        /** Permisiunile de cerut la rulare (ecranul de permisiuni A2). POST_NOTIFICATIONS (13+) e optionala. */
        fun requiredPermissions(): Array<String> = MeshEngine.requiredPermissions()

        private const val RETRY_FOREGROUND_MS = 5_000L
    }

    private val app = context.applicationContext
    private val engine = MeshRuntime.engine(app)
    private val ui = Handler(Looper.getMainLooper())

    override val members: StateFlow<List<Member>> = engine.members
    override val status: StateFlow<LinkStatus> = engine.status
    override val myPosition: StateFlow<MyPosition?> = engine.myPosition

    /** Ciclul merge fara serviciu (lipseau permisiunile): cand apar, il mutam in serviciu. */
    private val retryForeground = object : Runnable {
        override fun run() {
            if (!engine.isRunning || FestMeshService.isForeground) return
            if (FestMeshService.canRunInForeground(app)) FestMeshService.start(app)
            if (!FestMeshService.isForeground) ui.postDelayed(this, RETRY_FOREGROUND_MS)
        }
    }

    init {
        // ecranul inchis (ViewModel distrus): serviciul merge mai departe; fara serviciu, ciclul se opreste
        scope.coroutineContext[Job]?.invokeOnCompletion {
            ui.post {
                ui.removeCallbacks(retryForeground)
                if (!FestMeshService.isForeground) engine.stop()
            }
        }
        if (autoStart) ui.post { start() }
    }

    override fun start() {
        if (!FestMeshService.start(app)) {
            ui.removeCallbacks(retryForeground)
            ui.postDelayed(retryForeground, RETRY_FOREGROUND_MS)
        }
    }

    override fun stop() {
        ui.removeCallbacks(retryForeground)
        FestMeshService.stop(app)
    }

    override fun focus(mid: Int) = engine.focus(mid)
}
