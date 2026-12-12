# `ro.festmesh.app.crypto` – identitate și criptare (R3)

Kotlin pur (`javax.crypto`, `java.security`, base64url scris de mână); fără `android.*`, fără Bluetooth, fără UI.
Lucrează peste `LocationBlob` din R2 (`protocol/`). Gateway-ul vede doar `gid` și octeți criptați.
`java.util.Base64` **nu** se folosește: există abia de la API 26, iar aplicația are `minSdk 24`.

## Formatul QR (pentru Alex, A3)

```
festmesh:g1:<cheia, 32 B, base64url fără padding>[:<nume grup, URL-encoded UTF-8>]
```

- `g1` = versiunea formatului. Altă versiune (`g2`, …) → `parseQr` dă `null`.
- Cheia: exact 32 B → 43 de caractere din `A–Z a–z 0–9 - _`, fără `=`.
- Numele e opțional și **doar pentru afișare**: nu intră în `gid` și nici în criptare.
  Spațiul se scrie `%20`, diacriticele ca UTF-8 (`ș` = `%C8%99`), `:` = `%3A`.
- `parseQr` ignoră spațiile/newline-urile de la capete și dă `null` pentru orice altceva greșit
  (prefix, versiune, cheie ≠ 32 B, caractere invalide, nume corupt).

**Exemplu complet:** cheia `00 01 02 … 1F`, numele „Gașca mea”:

```
festmesh:g1:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8:Ga%C8%99ca%20mea
```

Fără nume: `festmesh:g1:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8`

```kotlin
val key = GroupKey.generate("Gașca mea")                // la crearea grupului
showQr(key.toQr())
val joined = GroupKey.parseQr(scannedText) ?: return showError("cod QR invalid")
```

**De înlocuit la A3:** ecranul de grup al Mirunei generează acum invitații demo
`festmesh-demo:v1:<uuid>` (`ui/group/DemoGroupInvite.kt`). Când se leagă ecranul de grup, ele se înlocuiesc cu
`GroupKey.generate(...).toQr()` / `GroupKey.parseQr(...)`. `parseQr` refuză intenționat invitațiile demo,
ca să nu fie confundate cu o cheie reală.

## Ce se derivă din cheie

| | cum | lungime |
|---|---|---|
| `gid` | `SHA-256(cheie)[0..8]`: ID-ul anonim al grupului, trimis gateway-ului | 8 B |
| cheia AES | `HKDF-SHA256(cheie, salt gol, info = "festmesh blob v1")`, nu cheia brută | 32 B |

### Vector de test cheie → gid (pentru Rareș, F1)

Firmware-ul trebuie să dea **același gid** pentru aceeași cheie (în prezent modul text folosește
`fnv64(nume grup)`, vezi CLAUDE.md, „Neconcordanță cunoscută”):

```
cheie (32 B, hex): 000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f
SHA-256(cheie):    630dcd2966c43366 91125448bbb25b4ff412a49c732db2c8abc1b8581bd710dd
gid = primii 8 B:  630dcd2966c43366      (în cadre, în ordinea asta: 63 0D CD 29 66 C4 33 66)
```

Cheia AES derivată pentru aceeași cheie: `20553c07373a59d6ce28951588e0db6dc26bb6334ac6c1eeb5980e83bc4bcd69`
(firmware-ul nu are nevoie de ea: blob-ul e opac pentru gateway).

## Blob-ul criptat

AES-256-GCM, cu nonce aleator la fiecare trimitere:

```
nonce(12) | LocationBlob criptat (18) | tag(16)  = 46 B   (≤ MAX_BLOB = 48)
AAD = gid(8) | mid(4) little endian
```

AAD-ul leagă blob-ul de grup și de expeditor: un blob copiat pe alt `mid` sau în alt grup nu se mai deschide.
`open` verifică și că `mid`-ul din interiorul blob-ului = `mid`-ul intrării din 0x81.
`open` dă `null` (nu aruncă) pentru: lungime greșită, alt grup, alt membru, orice octet modificat.

## Un ciclu (R2 + R3)

```kotlin
val cipher = BlobCipher(groupKey)
val gid = groupKey.gid
val mid = getOrCreateMid(store)                         // store = SharedPreferences, în R4

// trimitere: 13 + 46 = 59 B
val sealed = cipher.seal(LocationBlob(mid, lat, lon, nowSec, acc).encode(), gid, mid)
write(rx, Requests.encodeLoc(gid, mid, sealed))

// primire: după MembersAssembler
val friends = asm.members.mapNotNull { e ->
    cipher.open(e.blob, gid, e.mid)?.let(LocationBlob::decode)
}
```

## Identitate

`mid` = 4 B aleatori, generat o singură dată (`getOrCreateMid(store)`); 0 nu se folosește.
Salvarea stă în spatele interfeței `IdentityStore { loadMid(); saveMid(mid) }`; implementarea Android vine în R4.

## Ce nu e acoperit

- **Cheia de grup stă necriptată în SharedPreferences** (R4). Acceptabil pentru hackathon; în producție:
  Android Keystore / EncryptedSharedPreferences.
- **Fără rotirea cheii:** cine a avut QR-ul o dată poate citi locațiile grupului cât timp cheia e aceeași.
  Scoaterea cuiva din grup = grup nou, cu cheie nouă.
- **Aplicația de test (`android-test/`) trimite încă blob necriptat de 18 B.** Nu e compatibilă cu aplicația
  finală după criptare: aplicația finală nu poate deschide blob-urile ei (`open` → `null`), iar aplicația
  de test arată blob-urile de 46 B ca hex. În plus, aplicația de test calculează `gid` = SHA-256 al
  **textului** cheii, nu al celor 32 B, deci nici nu ajunge în același grup.
- Gateway-ul (casa grupului) vede în continuare `gid`, `mid`, mărimea și momentul fiecărui update
  (metadate), doar conținutul e ascuns.

## Teste

`app/src/test/java/ro/festmesh/app/crypto/` (inclusiv vectorii RFC 5869 pentru HKDF, RFC 4648 pentru
base64url și integrarea cu R2): `.\gradlew.bat testDebugUnitTest`, cu
`testImplementation("junit:junit:4.13.2")` în `app/build.gradle.kts`.
