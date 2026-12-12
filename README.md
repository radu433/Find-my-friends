# FestMesh – aplicația Android (hackathon)

Compilare: `./gradlew assembleDebug` → `app/build.nosync/outputs/apk/debug/app-debug.apk`
Teste (fără telefon): `./gradlew testDebugUnitTest`
(build-ul stă în `build.nosync/`, pe care iCloud nu îl sincronizează.)
Dacă terminalul spune „Unable to locate a Java Runtime”:
`export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`

## Structura (R1)

```
ro.festmesh
├── protocol/    cadrele binare 0x01/0x02/0x81/0x82, blob-ul de locație, reclama gateway-ului (fără Android, testat pe JVM)
├── crypto/      gid din cheia grupului, mid aleator; aici vine criptarea și QR-ul (R3)
├── ble/         scanarea, alegerea gateway-ului (scor + histerezis), conexiunea GATT
├── service/     MeshClient: ciclul complet scanare → alegere → cerere → răspuns; R4 îl pune într-un serviciu
├── data/        setările salvate, prietenii, poziția GPS (aici vine și localizarea din sală, L3)
├── onboarding/  pașii de pornire: permisiuni, Bluetooth, locație, baterie (A2)
└── debug/       ecranele noastre de test; UI-ul final îl fac colegele
```

Regula: `protocol/` și `crypto/` nu importă nimic din Android. Ecranele nu vorbesc direct cu
Bluetooth-ul, ci doar cu `MeshClient`.

## Cum folosește un ecran MeshClient

```kotlin
val client = MeshClient(context)
client.listener = object : MeshClient.Listener {
    override fun onChanged() { /* redesenează din client.friends, client.phase, client.stats … */ }
    override fun onLog(line: String) { }
}
client.start(cheieGrup, intervalSec)   // client.stop(save = true), client.cycleNow()
client.focus(midPrieten)               // FOCUS: 2 minute de cicluri la 4 s
client.shutdown()                      // la închiderea ecranului
```

Stare publică: `running`, `phase`, `nextCycleAt`, `friends` (+ `friendsVersion`), `gateways`,
`currentGateway`, `stats`, `focusActive()`, `location.current`, `mid`, `gid`.
R5 (Radu) o expune ca StateFlow.

## A2 · Pornirea aplicației (permisiuni, Bluetooth, locație, baterie)

Logica e în `ro.festmesh.onboarding.Onboarding` și nu are UI. Ecranele de pornire o folosesc așa:

```kotlin
override fun onResume() {
    super.onResume()
    val step = Onboarding.nextStep(this)      // ce lipsește acum, sau Step.DONE
    if (step == Step.DONE) { /* ecranul principal + pornește serviciul */ return }
    // arată ecranul pentru step: step.title, step.why (texte implicite, le puteți schimba)
}

// butonul principal al ecranului
Onboarding.perform(this, step)

// pașii opționali (step.required == false) pot avea „Mai târziu”;
// pentru Step.HUAWEI, același apel e butonul „Am făcut”
Onboarding.skip(this, step)
```

| Pas | Obligatoriu | Ce face butonul |
|---|---|---|
| `NO_BLE` | da | nimic: telefonul nu poate rula aplicația |
| `PERMS` | da | dialogul de permisiuni; după refuz definitiv deschide Setări (`opensSettings()` = true → „Deschide Setări”) |
| `NOTIF` | nu | dialogul de notificări (Android 13+), cerut o singură dată |
| `BT_ON` | da | dialogul „Pornești Bluetooth?” |
| `LOC_ON` | da | Setări → Locație |
| `BATTERY` | nu | dialogul „rulare în fundal”, cerut o singură dată |
| `HUAWEI` | nu | ecranul Huawei „Lansare aplicații” (doar pe Huawei/Honor) |

- Nu e nevoie de callback după dialoguri: la întoarcere vine `onResume()`, iar `nextStep()`
  recitește starea reală a telefonului.
- `Onboarding.watch(ctx) { … }` anunță când utilizatorul oprește Bluetooth sau locația din bara de
  sus. Înregistrați-l în `onResume()` și închideți-l (`close()`) în `onPause()`.
- Serviciul BLE (R4) pornește doar dacă `Onboarding.isReady(ctx)` e true; `MeshClient.start()`
  verifică și el.
- `Onboarding.missingOptional(ctx)` dă pașii opționali refuzați, pentru un avertisment discret pe
  ecranul principal (de ex. „aplicația se poate opri cu ecranul stins”).
