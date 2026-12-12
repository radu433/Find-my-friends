# relay/ – relee (R7)

Detecție colaborativă, ca la Find My (CLAUDE.md → „Relee: detecție colaborativă”), varianta **doar Android**.
Pachet separat: nu atinge `protocol/ crypto/ ble/ service/ data/`. Se poate muta cu totul în aplicația finală
(schimbat doar `package`).

## Formatul

- **Semnalul telefonului** (advertising neconectabil, fără nume, fără putere TX, `ADVERTISE_MODE_BALANCED`,
  `ADVERTISE_TX_POWER_HIGH`): manufacturer data `FF FF | 0xFB | gid(8) | mid(4 LE)` = 15 B.
  Gateway-urile au doar 4 B după `FF FF`, deci nu se confundă.
- **Cerere `0x03 SIGHT`** (pe RX, în aceeași conexiune, după răspunsul la `0x01`):
  `0x03 | n(1) | n × { gid(8) | mid(4) | rssi(int8) | vârstă_sec(uint16 LE) } | blob_releu(0–48)`, n = 1..3.
- **Răspuns**: `0x83 | acceptate(1)`.

## Fișiere

| Fișier | Ce face |
|---|---|
| `RelayProtocol.kt` | constante, `PhoneSignal` (semnalul), `SightCodec` (0x03 / 0x83). Kotlin pur, testat. |
| `ObservationStore.kt` | observațiile: păstrate 2 min, una per (gid, mid), RSSI max pe 5 s, alegerea a max 3. Kotlin pur, testat. |
| `Relay.kt` | **interfața pentru serviciu**: emițător + ascultător + cererea 0x03. |
| `RelayDebugActivity.kt` | ecran „Relee debug” pentru test telefon-la-telefon (fără gateway). |

## Cum se leagă în serviciu (pentru Radu)

```kotlin
val relay = Relay(context) { msg -> log(msg) }

// la pornirea serviciului (după permisiuni: Relay.requiredPermissions())
relay.startSignal(gid, mid)

// scanarea existentă: adaugă filtrul LÂNGĂ filtrul NUS (filtrele se combină cu SAU),
// ca să nu pornești o a doua scanare (Android: max 5 porniri în 30 s)
scanner.startScan(listOf(nusFilter, relay.scanFilter()), settings, cb)

// în onScanResult, înainte de partea de gateway
if (relay.onScanResult(result)) return      // era semnal de telefon, nu gateway

// în conexiune, după ce a venit ultima parte 0x81 a răspunsului la 0x01:
val sight = relay.buildSightRequest(blobMeu)   // același blob ca în 0x01; null = nimic de trimis
if (sight != null) write(RX, sight) else disconnect()

// cadrul primit după 0x03
relay.onSightResponse(frame)?.let { acceptate -> disconnect() }   // 0x83 -> observațiile ies din listă
// la timeout / eroare: nu face nimic, observațiile rămân pentru ciclul următor (max 2 min)

// la oprirea serviciului
relay.stopSignal()
```

Note:
- Manifest: `BLUETOOTH_ADVERTISE` e adăugată; trebuie cerută și la rulare (`Relay.requiredPermissions()`).
  `MainActivity` nu o cere încă.
- Advertising-ul trăiește cât trăiește procesul: în aplicația finală `Relay` trebuie ținut în foreground service.
- Telefonul nu își raportează propriul semnal (`startSignal` îl pune pe lista de ignorat).
- Ce face firmware-ul cu 0x03 (F2, Rareș) nu e gata: dacă gateway-ul răspunde `0x82 03` (cadru invalid),
  observațiile rămân în listă și expiră singure.

## Test fără gateway

1. Instalează aplicația pe **2 telefoane Android**; apare o a doua iconiță, **„Relee debug”**.
2. Pe amândouă: START (dă permisiunile Bluetooth). „semnal: DA” = emite.
3. În câteva secunde fiecare îl vede pe celălalt la „Am auzit”, cu RSSI și vârstă. Îndepărtează un telefon:
   RSSI scade; oprește-l: după 2 min dispare.
4. SIGHT afișează octeții cererii 0x03 care ar pleca la gateway (nu trimite nimic).
5. Verificare independentă: în **nRF Connect → Scanner**, un telefon cu START apare cu
   manufacturer data `0xFFFF` = `FB …` (13 B).

## Teste unitare

```
gradlew test        (sau în Android Studio: click dreapta pe folderul test/ → Run Tests)
```
`SightCodecTest` (encoder 0x03, răspuns 0x83, semnal) și `ObservationStoreTest` (2 min, deduplicare, alegere max 3).

## Radar (A6)

Același semnal `0xFB`, fără gateway. `RadarTracker.kt` (Kotlin pur, testat în `RadarTrackerTest`):
nivel = mediana RSSI pe 2 s; tendință = mediana ultimelor 3 s față de cele 3 s dinainte
(diferență ≥ 3 dB → „te apropii” / „te depărtezi”); fără pachet 5 s → „semnal pierdut”;
bip între 2 s (−100 dBm) și 0,15 s (−45 dBm). `RadarActivity.kt` = ecranul **„Radar”** (a treia iconiță).

Test: 2 telefoane, START pe amândouă (pe unul în „Radar”, pe celălalt în „Radar” sau „Relee debug”).
Pe telefonul care caută, apeși pe celălalt în listă, apoi te apropii / te depărtezi: numărul crește / scade,
bipul se îndesește, apare „TE APROPII” / „TE DEPĂRTEZI”. Rotit încet 360°: semnalul e cel mai slab
când corpul tău e între telefoane.
