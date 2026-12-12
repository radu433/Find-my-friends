package ro.festmesh.app.data

// Contractul dintre stratul de date si interfata (R5).
// Doar valori imuabile (val, List), ca Compose sa nu recompuna inutil.

/** De unde vine locatia unui membru. */
enum class Source {
    /** Telefonul prietenului a trimis-o el insusi, printr-un gateway. */
    DIRECT,

    /** Alt telefon l-a auzit si a raportat (bitul 7 din len in 0x81 – viitor, inca neimplementat). */
    RELAY,
}

/** Un prieten din grup, asa cum il vede UI-ul. Telefonul propriu nu apare niciodata in lista. */
data class Member(
    /** ID-ul membrului (4 B, aleator la instalare). Numele il pune UI-ul (din grupul QR). */
    val mid: Int,
    /** Grade WGS84. */
    val lat: Double,
    val lon: Double,
    /** Precizia GPS a prietenului, in metri; null = necunoscuta (format vechi / pozitie simulata). */
    val accuracyM: Int?,
    /** Vechimea locatiei, in secunde (0 = tocmai primita). */
    val ageSec: Int,
    val source: Source,
    /** Distanta de la mine pana la el, in metri; null daca nu am locatia mea. */
    val distanceM: Float?,
    /** Precizia mea + a lui, in metri; null daca lipseste oricare dintre ele. */
    val uncertaintyM: Int?,
    /** Am pornit FOCUS pe acest prieten (update rapid, 2 min). */
    val inFocus: Boolean,
)

/** Starea legaturii cu reteaua de gateway-uri. */
data class LinkStatus(
    /** Serviciul ruleaza (START apasat). */
    val running: Boolean,
    /** Numele gateway-ului curent, ex. "FestGW-C2F0"; null daca nu e conectat la niciunul. */
    val gateway: String?,
    /** Secunde de la ultimul ciclu reusit; null daca n-a reusit niciunul. */
    val lastOkAgoSec: Int?,
    /** Ultima eroare, text pentru utilizator; null daca ultimul ciclu a reusit. */
    val lastError: String?,
    /** Mod rapid activ (eu am pornit un FOCUS sau cineva ma urmareste). */
    val focusActive: Boolean,
)

/** Pozitia mea. */
data class MyPosition(
    val lat: Double,
    val lon: Double,
    /** Precizia in metri; null = necunoscuta. */
    val accuracyM: Int?,
)
