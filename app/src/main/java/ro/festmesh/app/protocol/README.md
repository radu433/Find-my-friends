# `ro.festmesh.app.protocol` – protocolul telefon ↔ gateway (R2)

Kotlin pur: fără `android.*`, fără Bluetooth, fără UI, fără criptare. Se testează pe JVM.
Octeții sunt cei din CLAUDE.md („Protocolul binar”) și din `MainActivity.kt` al aplicației de test
(`android-test/`, testată pe plăci: 39/39 cicluri). Totul e little endian.

## Ce conține

| | |
|---|---|
| `Constants.kt` | `OP_LOC` 0x01, `OP_FOCUS` 0x02, `OP_MEMBERS` 0x81, `OP_ERROR` 0x82, erorile 1–4 + `ERROR_TEXT`, `GID_LEN` 8, `MAX_BLOB` 48, `RELAY_BIT` 0x80 |
| `Requests.encodeLoc(gid, mid, blob)` | `0x01 \| gid(8) \| mid(4) \| blob(0–48)`; `IllegalArgumentException` dacă gid ≠ 8 B sau blob > 48 B |
| `Requests.encodeFocus(gid, mid, friendMid)` | `0x02 \| gid(8) \| mid(4) \| mid_prieten(4)`, exact 17 B |
| `Frames.decode(bytes)` | → `Frame.MembersPart` / `Frame.Error` / `Frame.Invalid`; nu aruncă niciodată |
| `Entry` | `mid`, `ageSec`, `relay` (bitul 7 din len), `blob` (len & 0x7F octeți) |
| `MembersAssembler` | adună părțile 0x81 până la `last`; semnalează părți lipsă / în altă ordine / repetate / trunchiate și mid-uri duplicate (păstrează ultima valoare); `reset()` |
| `LocationBlob` | `encode()` → 18 B; `decode()` acceptă 16 B (`accuracyM = null`) și 18 B, altfel `null` |
| `GatewayAdvert.parse(md)` | `FF FF \| id(2) \| putere(int8) \| încărcare(uint8)`, exact 6 B, altfel `null` |

`MembersPart.problem != null` = cadru trunchiat sau cu octeți în plus; `entries` conține ce s-a putut citi.
`Frame.Error.tryOtherGateway` e `true` doar pentru codul 4 (gateway ocupat); 1/2/3 nu se rezolvă schimbând gateway-ul.

## Un ciclu (ce va face serviciul din R4)

```kotlin
val blob = LocationBlob(mid, lat, lon, System.currentTimeMillis() / 1000, accuracyM).encode()
write(rx, Requests.encodeLoc(gid, mid, blob))         // după MTU 247 + notificări pe TX

val asm = MembersAssembler()
onNotify { bytes ->                                   // fiecare notificare de pe TX
    when (val f = Frames.decode(bytes)) {
        is Frame.MembersPart -> if (asm.add(f)) done(asm.members, asm.focusSec, asm.problems)
        is Frame.Error -> fail(f.text, otherGateway = f.tryOtherGateway)
        is Frame.Invalid -> log(f.reason)
    }
}
// timeout 4 s de la scriere: îl ține serviciul, nu asamblorul

val friends = asm.members.mapNotNull { e -> LocationBlob.decode(e.blob)?.let { e to it } }
```

Pentru `accuracyM` din Android: `if (loc.hasAccuracy()) ceil(loc.accuracy).toInt() else null`;
`null` și pentru poziția simulată. `encode()` plafonează la 0xFFFE și scrie 0xFFFF pentru `null`.

**Atenție la advertising:** `ScanRecord.getManufacturerSpecificData(0xFFFF)` întoarce octeții **fără** `FF FF`.
`GatewayAdvert.parse` vrea octeții cu tot cu ID-ul de companie:
`GatewayAdvert.parse(byteArrayOf(-1, -1) + md)`.

## Ce rămâne

- **R3 – criptarea:** `LocationBlob.encode()` dă textul în clar (18 B). R3 îl criptează (AES-GCM:
  `nonce(12) | text(18) | tag(16)` = 46 B ≤ `MAX_BLOB`) înainte de `encodeLoc` și îl decriptează
  înainte de `LocationBlob.decode`. Protocolul nu se schimbă: blob-ul e opac pentru gateway.
- **R4 – serviciul:** scanare BLE + alegerea gateway-ului (scor + histerezis), conectare, MTU,
  notificări, timeout 4 s, reîncercări, foreground service; expune datele prin `FriendsRepository` (R5).
- **Relee (0x03 SIGHT, bitul relay):** sunt încă PROPUNERE în CLAUDE.md. Aici există doar citirea bitului 7.

## Teste

`app/src/test/java/ro/festmesh/app/protocol/`: `.\gradlew.bat testDebugUnitTest`.
Proiectul are nevoie de JUnit 4 în `app/build.gradle.kts`:

```kotlin
testImplementation("junit:junit:4.13.2")
```
