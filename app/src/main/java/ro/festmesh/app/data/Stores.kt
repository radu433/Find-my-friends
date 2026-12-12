package ro.festmesh.app.data

import android.content.Context
import ro.festmesh.app.crypto.GroupKey
import ro.festmesh.app.crypto.IdentityStore

private const val PREFS = "festmesh"

/**
 * Unde sta cheia grupului. Ecranul de grup (A3, Alex) apeleaza [save] dupa „creeaza grup”
 * (`GroupKey.generate(nume)`) sau dupa scanarea unui QR valid (`GroupKey.parseQr(text)`).
 * Repository-ul citeste cheia la fiecare ciclu, deci schimbarea grupului se aplica de la ciclul urmator.
 */
interface GroupStore {
    fun load(): GroupKey?
    fun save(key: GroupKey)
    fun clear()
}

/** Cheia tinuta ca text QR in SharedPreferences (necriptata; acceptat pentru hackathon, vezi crypto/README.md). */
class PrefsGroupStore(context: Context) : GroupStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): GroupKey? = prefs.getString(KEY_GROUP, null)?.let { GroupKey.parseQr(it) }
    override fun save(key: GroupKey) { prefs.edit().putString(KEY_GROUP, key.toQr()).apply() }
    override fun clear() { prefs.edit().remove(KEY_GROUP).apply() }

    companion object {
        const val KEY_GROUP = "group_qr"
    }
}

/**
 * Pana cand ecranul de grup (A3) salveaza o cheie reala: daca nu e salvat niciun grup, toate telefoanele
 * folosesc grupul de test (cheia 00 01 … 1F, gid 630dcd2966c43366 – acelasi vector ca pentru firmware, F1).
 * Doar pentru teste: oricine are aplicatia e in acest grup. Se scoate din [DataSource.TEST_GROUP_IF_EMPTY].
 */
class TestGroupFallback(private val inner: GroupStore) : GroupStore by inner {
    override fun load(): GroupKey? = inner.load() ?: TEST_GROUP

    companion object {
        val TEST_GROUP = GroupKey(ByteArray(GroupKey.KEY_LEN) { it.toByte() }, "grup de test")
    }
}

/** mid-ul telefonului, generat o data (crypto/getOrCreateMid). */
class PrefsIdentityStore(context: Context) : IdentityStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun loadMid(): Int? = if (prefs.contains(KEY_MID)) prefs.getInt(KEY_MID, 0) else null
    override fun saveMid(mid: Int) { prefs.edit().putInt(KEY_MID, mid).apply() }

    companion object {
        const val KEY_MID = "mid"
    }
}
