package ro.festmesh.app.runtime

import android.content.Context
import ro.festmesh.app.data.DataSource
import ro.festmesh.app.data.PrefsIdentityStore

/**
 * Un singur MeshEngine pe proces: il folosesc si ecranele (prin RealFriendsRepository), si serviciul din prim-plan.
 * Asa starea (prietenii, gateway-ul curent, focusul) nu se pierde cand ecranul e recreat sau inchis.
 */
object MeshRuntime {
    @Volatile
    private var engine: MeshEngine? = null

    fun engine(context: Context): MeshEngine =
        engine ?: synchronized(this) {
            engine ?: MeshEngine(
                context.applicationContext,
                DataSource.groupStore(context),
                PrefsIdentityStore(context),
            ).also { engine = it }
        }
}
