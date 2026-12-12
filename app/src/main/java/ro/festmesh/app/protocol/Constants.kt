package ro.festmesh.app.protocol

// Protocolul binar telefon <-> gateway (CLAUDE.md, „Protocolul binar”).
// Referinta pentru octeti: MainActivity.kt din aplicatia de test (android-test/).
// Toate valorile multi-octet sunt little endian.

/** Cerere: locatia mea + cer locatiile grupului. */
const val OP_LOC = 0x01

/** Cerere: update rapid de la un prieten (fara locatia mea). */
const val OP_FOCUS = 0x02

/** Raspuns: o parte din lista membrilor. */
const val OP_MEMBERS = 0x81

/** Raspuns: eroare. */
const val OP_ERROR = 0x82

const val ERR_HOME_UNREACHABLE = 1
const val ERR_HOME_TIMEOUT = 2
const val ERR_BAD_FRAME = 3
const val ERR_BUSY = 4

/** Textele erorilor 0x82, ca in aplicatia de test. */
val ERROR_TEXT: Map<Int, String> = mapOf(
    ERR_HOME_UNREACHABLE to "casa grupului e inaccesibila",
    ERR_HOME_TIMEOUT to "casa n-a raspuns in 3 s",
    ERR_BAD_FRAME to "cadru invalid",
    ERR_BUSY to "gateway ocupat",
)

const val GID_LEN = 8
const val MID_LEN = 4
const val MAX_BLOB = 48

/** Bitul 7 din len in intrarile 0x81: intrare prin releu (PROPUNERE in CLAUDE.md, firmware-ul nu-l seteaza inca). */
const val RELAY_BIT = 0x80
const val LEN_MASK = 0x7F

/** 0x01 | gid(8) | mid(4) */
const val LOC_HEADER_LEN = 1 + GID_LEN + MID_LEN

/** 0x02 | gid(8) | mid(4) | mid_prieten(4) */
const val FOCUS_LEN = 1 + GID_LEN + MID_LEN + MID_LEN

/** 0x81 | part(1) | ultim(1) | focusSec(2) | n(1) */
const val MEMBERS_HEADER_LEN = 6

/** mid(4) | varsta_sec(2) | len(1) */
const val ENTRY_HEADER_LEN = 7

/** ID-ul de companie din manufacturer data (0xFFFF = rezervat pentru teste). */
const val MANUF_ID = 0xFFFF

/** Service data din scan response cu pozitia gateway-ului (UUID16 0xFFF0, valoare de test): [GatewayPosition]. */
const val GATEWAY_POSITION_UUID = "0000fff0-0000-1000-8000-00805f9b34fb"
