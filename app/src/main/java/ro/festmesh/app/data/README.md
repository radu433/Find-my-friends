# `ro.festmesh.app.data` – contractul date → UI (R5)

Ecranele citesc **doar** din `FriendsViewModel`. Acum datele sunt false (`FakeFriendsRepository`);
când e gata serviciul real (R4) se schimbă o singură linie în `FriendsViewModel.Factory`, ecranele rămân la fel.

## Dependențe (le adaugi tu în `app/build.gradle.kts`)

Contractul nu modifică `build.gradle.kts`, ca să nu intre în conflict cu al tău:

```kotlin
implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
// pentru ecrane (Compose):
implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")   // collectAsStateWithLifecycle
implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4") // viewModel(factory = ...)
```

## Clasele

**`Member`**: un prieten (telefonul tău nu apare niciodată în listă).

| câmp | tip | înseamnă | `null` = |
|---|---|---|---|
| `mid` | `Int` | ID-ul membrului; numele îl pui tu (din grupul QR) | – |
| `lat`, `lon` | `Double` | grade | – |
| `accuracyM` | `Int?` | precizia GPS a lui, metri | precizie necunoscută → afișezi „±?” |
| `ageSec` | `Int` | vechimea locației, secunde | – |
| `source` | `Source` | `DIRECT` sau `RELAY` | – |
| `distanceM` | `Float?` | distanța de la tine la el, metri | nu ai locația ta → nu afișezi distanța |
| `uncertaintyM` | `Int?` | precizia ta + a lui, metri | lipsește una dintre ele → „D m (±?)” |
| `inFocus` | `Boolean` | ai pornit FOCUS pe el | – |

**`LinkStatus`**: `running` (START apăsat), `gateway` (ex. „FestGW-C2F0”, `null` = neconectat),
`lastOkAgoSec` (`null` = niciun ciclu reușit încă), `lastError` (`null` = totul e în regulă),
`focusActive` (mod rapid: update la 4 s).

**`MyPosition`**: `lat`, `lon`, `accuracyM` (`null` = necunoscută). Tot `MyPosition` e `null` cât nu există locație.

**`Source`**: `DIRECT` = locația trimisă de telefonul lui. `RELAY` = alt telefon l-a auzit (viitor).
Corespunde lui `LocationSource.Direct/Relay` din `ui.friends`.

## Cum afișezi

- **Distanța** (aceeași regulă ca în aplicația de test):
  - `distanceM <= uncertaintyM` → „aproape (sub ~`uncertaintyM` m)”;
  - altfel → „`distanceM` m (±`uncertaintyM`)”;
  - `uncertaintyM == null` → „`distanceM` m (±?)”.
- **Releu**: `source == RELAY` → „prin releu, ±`accuracyM` m” (ex. „prin releu, ±10 m”), cu stil de poziție
  aproximativă (punct estompat / contur punctat).
- **Cercul de incertitudine** pe hartă: centrul în `lat`/`lon`, **raza = `accuracyM`** metri.
  Dacă `accuracyM == null`, nu desenezi cerc (doar punctul, cu „±?”).
- **Vechime**: `ageSec` crește în fiecare secundă și revine la 0 la fiecare update (30 s; 4 s în FOCUS).

## Exemplu (Compose)

```kotlin
val viewModel: FriendsViewModel = viewModel(factory = FriendsViewModel.Factory)
val members by viewModel.members.collectAsStateWithLifecycle()
val status by viewModel.status.collectAsStateWithLifecycle()
val me by viewModel.myPosition.collectAsStateWithLifecycle()
FriendsScreen(members, status, me, onFocus = viewModel::focus)
```

## Datele false

`FakeFriendsRepository` pornește singur. Poziția ta e fixă (44.4268, 26.1025), cu ±8 m. Sunt 4 prieteni:

| mid | unde | precizie | ce testezi |
|---|---|---|---|
| `1A2B3C4D` | 1–15 m | ±5 m | trece între „aproape” și „D m (±13)” |
| `5E6F7081` | ~120 m | ±25 m | distanță normală, cerc mare |
| `92A3B4C5` | ~60 m | ±10 m | `RELAY` |
| `D6E7F809` | ~250 m | `null` | „±?”, vechime ~150–180 s, nu se mișcă |

`focus(mid)` pune `inFocus = true` și `focusActive = true` pentru 2 minute, iar prietenul acela se actualizează la 4 s.
`stop()` îngheață pozițiile, iar vechimile cresc în continuare.

## Datele reale (R4) și comutatorul „date demo”

`FriendsViewModel.Factory` folosește acum **`RealFriendsRepository`** (BLE + gateway-uri, pornește singur).
Date false (`FakeFriendsRepository`), fără plăci:

- `DataSource.setDemo(context, true)` (pentru un comutator în setări) – se aplică la următoarea pornire a aplicației;
- sau local, `DataSource.DEMO_BY_DEFAULT = true`;
- automat pe dispozitive fără BLE (emulator);
- `FriendsViewModel.DemoFactory` – mereu date false (preview-uri).

Cu datele reale, `mid`-urile sunt aleatorii (nu mai sunt cele 4 din tabelul de mai sus); numele vin din grup.
`status.lastError` spune ce lipsește („lipsesc permisiunile: …”, „Bluetooth-ul e oprit”, „niciun gateway în rază”).
Grupul: `GroupStore` (`Stores.kt`); până la ecranul de grup real (A3) se folosește grupul de test.

**Etapa B – serviciul din prim-plan:** `start()` (apelat singur când se deschide ecranul de prieteni) pornește
`runtime/FestMeshService`: ciclul merge și cu ecranul stins sau aplicația închisă, cu o notificare permanentă
(„FestMesh – conectat la FestGW-…”, numărul de prieteni) și un buton **STOP**. `stop()` sau STOP din notificare
opresc tot (scanare, conexiune, locație, notificare); `status.running` devine `false`.
- Serviciul pornește doar dacă permisiunile de Bluetooth și locație sunt acordate; altfel ciclul merge cât e
  deschisă aplicația și se reîncearcă la 5 s (după ce ecranul A2 le cere).
- `POST_NOTIFICATIONS` (Android 13+) e opțională: fără ea serviciul merge, dar notificarea nu se vede.
- Pe Huawei: „Lansare aplicații” → manual pentru FestMesh și scutirea de la optimizarea bateriei (ecranul A2).

## Cum aduci contractul în branch-ul tău

```
git checkout <branch-ul tău> && git pull origin main
```

(după ce PR-ul R5 e în `main`). Fișierele intră în `app/src/main/java/ro/festmesh/app/data/`, fără conflicte.
Apoi adaugi dependențele de mai sus.
