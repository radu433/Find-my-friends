package ro.festmesh.data

import android.content.Context
import ro.festmesh.crypto.Identity

/** Ce tine minte aplicatia intre porniri (SharedPreferences „fest”). */
class Settings(context: Context) {

    private val p = context.applicationContext.getSharedPreferences("fest", Context.MODE_PRIVATE)

    /** Id-ul meu de membru: generat la prima pornire, apoi acelasi mereu. */
    val mid: Int = p.getInt(K_MID, 0).let { saved ->
        if (saved != 0) saved
        else Identity.newMemberId().also { p.edit().putInt(K_MID, it).apply() }
    }

    var group: String
        get() = p.getString(K_GROUP, DEFAULT_GROUP) ?: DEFAULT_GROUP
        set(v) = p.edit().putString(K_GROUP, v).apply()

    var intervalSec: Int
        get() = p.getInt(K_INTERVAL, DEFAULT_INTERVAL_SEC)
        set(v) = p.edit().putInt(K_INTERVAL, v).apply()

    /** Daca ciclurile pornesc singure la deschiderea aplicatiei (true dupa START, false dupa STOP). */
    var autostart: Boolean
        get() = p.getBoolean(K_AUTOSTART, false)
        set(v) = p.edit().putBoolean(K_AUTOSTART, v).apply()

    private companion object {
        const val K_MID = "mid"
        const val K_GROUP = "group"
        const val K_INTERVAL = "interval"
        const val K_AUTOSTART = "autostart"
        const val DEFAULT_GROUP = "prieteni-test"
        const val DEFAULT_INTERVAL_SEC = 30
    }
}
