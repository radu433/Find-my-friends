package ro.festmesh.app.data

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope

/**
 * Comutatorul „date demo”: RealFriendsRepository (implicit) sau FakeFriendsRepository (UI fara placi).
 * Se citeste cand se creeaza FriendsViewModel, deci o schimbare se vede la urmatoarea pornire a aplicatiei.
 */
object DataSource {
    /** Valoarea implicita a comutatorului. Miruna: pune true local daca lucrezi fara placi si fara ecran de setari. */
    const val DEMO_BY_DEFAULT = false

    /** Grupul de test cat timp ecranul de grup (A3) nu salveaza o cheie reala; vezi TestGroupFallback. */
    const val TEST_GROUP_IF_EMPTY = true

    private const val PREFS = "festmesh_settings"
    private const val KEY_DEMO = "demo_data"

    /** Date demo daca asa e setat sau daca dispozitivul nu are BLE (ex. emulator). */
    fun isDemo(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DEMO, DEMO_BY_DEFAULT) ||
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    /** Pentru un comutator „date demo” in setari. */
    fun setDemo(context: Context, demo: Boolean) {
        prefs(context).edit().putBoolean(KEY_DEMO, demo).apply()
    }

    fun groupStore(context: Context): GroupStore =
        PrefsGroupStore(context).let { if (TEST_GROUP_IF_EMPTY) TestGroupFallback(it) else it }

    fun createRepository(context: Context, scope: CoroutineScope): FriendsRepository =
        if (isDemo(context)) FakeFriendsRepository(scope)
        else RealFriendsRepository(context, scope, groupStore(context), PrefsIdentityStore(context))

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
