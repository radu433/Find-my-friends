package ro.festmesh.app.data

import kotlinx.coroutines.flow.StateFlow

/**
 * Sursa de date pentru ecrane. Implementari:
 *  - [FakeFriendsRepository]: date false, pentru UI (acum);
 *  - repository-ul real peste BLE + gateway-uri (R4, mai tarziu).
 * Functiile se apeleaza de pe firul principal.
 */
interface FriendsRepository {
    /** Prietenii din grup (fara mine), in ordine stabila. */
    val members: StateFlow<List<Member>>

    val status: StateFlow<LinkStatus>

    /** Pozitia mea; null daca nu exista inca o locatie. */
    val myPosition: StateFlow<MyPosition?>

    /** Porneste ciclurile de update (echivalentul butonului START). */
    fun start()

    /** Opreste ciclurile; ultimele date raman, iar vechimea lor continua sa creasca. */
    fun stop()

    /** Cere update rapid de la prietenul [mid] pentru 2 minute. */
    fun focus(mid: Int)
}
