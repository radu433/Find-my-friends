package ro.festmesh.app.crypto

import java.security.SecureRandom

/** Unde se tine mid-ul. Implementarea Android (SharedPreferences) vine in R4. */
interface IdentityStore {
    fun loadMid(): Int?
    fun saveMid(mid: Int)
}

/**
 * mid-ul telefonului: 4 B aleatori, generati o singura data la instalare.
 * 0 nu e folosit (aplicatia de test il trateaza ca „lipsa”), asa ca un 0 salvat se regenereaza.
 */
fun getOrCreateMid(store: IdentityStore, random: SecureRandom = SecureRandom()): Int {
    store.loadMid()?.takeIf { it != 0 }?.let { return it }
    var mid = 0
    while (mid == 0) mid = random.nextInt()
    store.saveMid(mid)
    return mid
}
