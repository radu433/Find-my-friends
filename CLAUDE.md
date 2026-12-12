# FestMesh – rețeaua dintre gateway-uri

Context pentru Claude: sistem de localizare a prietenilor la festivaluri, fără semnal mobil și fără internet.
Acest fișier descrie deciziile luate pentru **rețeaua dintre gateway-uri** și motivele lor.
Respectă deciziile de mai jos; dacă propui altceva, spune explicit ce schimbi și de ce.

> **Copie pentru echipă:** documentul „FestMesh – rețeaua dintre gateway-uri”
> (https://claude.ai/artifact/J9hJswHmeAecEwMdkGsgFC). Când se schimbă ceva aici, se actualizează și documentul.
>
> **Actualizare 10.12.2026.** Secțiunile marcate **(NOU)** au fost adăugate după testele cu aplicația
> Android de test și după discuțiile despre rază și relee. Cele marcate **PROPUNERE** nu sunt încă
> decizii: trebuie confirmate de echipă (Rareș + Alex) înainte de implementare.
> Secțiunea „Starea actuală a firmware-ului” a fost rescrisă după codul urcat pe plăci la această dată.
>
> **Actualizare 11.12.2026.** Adăugată secțiunea **„Platforma iOS – OPȚIONAL”**: se face doar după ce
> aplicația Android e gata și demo-ul (11.12, 20:00–22:00) a trecut. Nu blochează nimic din partea Android.
>
> **Actualizare 12.12.2026.** Decis: blob-ul de locație crește la **18 B** și include **precizia GPS**
> (uint16, metri), pentru cercul de incertitudine de pe hartă. Vezi „Precizia GPS și cercul de incertitudine”.
> După-amiază: adăugate „Codul și repo-ul”, criptarea implementată (R3, format QR), măsurătorile de rază
> ale Irinei, semnalul telefonului `0xFB` ca format ales pentru acum și releele implementate experimental
> în aplicația de test.
> Seara: **poziția în interior din gateway-uri, etapa 1** (gateway-ul cel mai apropiat după RSSI) scrisă în
> aplicația finală, pe branch-ul `rares/indoor-pos`. Vezi „Localizare în interior după gateway-uri”.

## Codul și repo-ul (NOU, 12.12.2026)

Repo: `radu433/Find-my-friends` (GitHub).

| Unde | Ce e |
|---|---|
| `app/` (rădăcină), pachet `ro.festmesh.app` | **Aplicația finală** (Miruna, Jetpack Compose, minSdk 24). Ecranele: prieteni, hartă, grup cu QR (zxing). |
| `app/.../data/` | **R5** – contractul date → UI: `Member`, `LinkStatus`, `MyPosition`, `FriendsRepository` (StateFlow), `FakeFriendsRepository`, `FriendsViewModel` + `Factory`. |
| `app/.../protocol/` | **R2** – cadrele `0x01`/`0x02`/`0x81`/`0x82`, `MembersAssembler`, `LocationBlob` (16/18 B), `GatewayAdvert` (exact 4 B după `FF FF`). Kotlin pur, unit teste. |
| `app/.../crypto/` | **R3** – `GroupKey`, format QR, `gid`, HKDF, `BlobCipher` (AES-GCM, 46 B), `Identity` (`mid`). Kotlin pur, unit teste (84 de teste R2 + R3). |
| `app/.../service/`, `ble/`, `data/RealFriendsRepository` | **R4 – etapa A gata** pe branch-ul `r4-service` (din `frontend`): ciclul real cu criptare, scor + histerezis reparat, status 133, poziție veche, GroupStore (`DataSource.groupStore`), comutator demo; 129 de teste. Netestat încă pe plăci. Etapa B: foreground service. Fără grup salvat se folosește grupul de test (cheia `00..1F`). |
| Test pe plăci R4 etapa A (12.12, 17:15) | 3 plăci, S23 + Huawei, aplicația finală: 84 de cicluri OK pe S23, 9/9 pe Huawei, 0 nedecriptate, FOCUS în ambele sensuri (4–7 s), fără ping-pong, casa mutată la scoaterea plăcii, reconectare în 3 s după repornirea plăcilor (prietenul înapoi în ~70 s), Bluetooth oprit/pornit recuperat; schimb 1,1–2,3 s. |
| `alex/hackaton` | Proiect separat al lui Alex (`app/`, pachet `ro.festmesh`), testat pe Huawei 37/37. Referință; **nu se face merge** în `main`/`frontend` (se ciocnește cu `app/` al Mirunei). |
| `android-test/`, pachet `ro.fmf.test` | Aplicația de test (prototip, referința care a mers 39/39 cicluri). Trimite blob **necriptat** de 18 B, iar `gid` = SHA-256(textul cheii) → nu se înțelege cu aplicația finală. |
| `docs/masuratori_raza.md` | Măsurătorile de rază ale Irinei (12.12). |
| `rares/indoor-pos` (din `main`) | Poziția în interior, etapa 1: `protocol/GatewayPosition` (service data `0xFFF0`), `service/IndoorLocator`, alegerea GPS / gateway în `runtime/MeshEngine`; 16 teste noi. Partea Kotlin pur testată (57 de teste trecute); `GatewayScanner` + `MeshEngine` necompilate încă (lipsea SDK 37 la Rareș). |

Branch-uri: `main` (R2, R3, R5, android-test, docs), `frontend` (aplicația Mirunei, aduce `main` cu `git pull origin main`),
`alex+radu`, `irina/r7-relee` (relee + radar în aplicația de test), `r4-service`.
Regula de lucru: fișiere noi în `app/...` pe un branch din `main` + PR spre `main`; ce atinge `AndroidManifest.xml`,
`build.gradle.kts` sau `Factory` se face pe un branch din `frontend` + PR spre `frontend`. Fără merge fără review.

## Arhitectura pe scurt

```
telefon ──BLE──> gateway ──ESP-NOW──> ... ──ESP-NOW──> gateway ──BLE──> telefon
```

- **Telefoanele NU sunt noduri de rețea.** Nu există P2P între telefoane. Fiecare telefon se conectează
  independent, prin BLE, la un gateway. (Diferența față de Meshtastic/Bridgefy.)
  *Excepție propusă: semnal BLE pasiv + detecție colaborativă – vezi secțiunea „Relee” mai jos.*
- **Gateway-urile sunt fixe, suspendate** deasupra mulțimii (vizibilitate directă între ele, topologie stabilă).
- Între gateway-uri e un **mesh de infrastructură** (partial mesh, multi-hop): fiecare gateway vede direct
  câțiva vecini și ajunge la restul prin ei.
- Totul e local: ESP-NOW folosește radioul Wi-Fi direct, MAC la MAC, fără router, IP sau internet.
- Modelul de business e B2B: organizatorul festivalului instalează gateway-urile și integrează funcția
  în aplicația lui. Argumentul principal pentru organizator e **siguranța** (densitatea mulțimii, staff, persoane pierdute).

## Hardware și platformă

- Prototip: ESP32 (~30 lei/buc.). În producție se poate trece pe hardware mai performant fără să se schimbe conceptul.
- ESP32-S2 nu are Bluetooth – nu se folosește.
- PlatformIO cu platforma **pioarduino** (Arduino core 3.x), bibliotecă **NimBLE-Arduino 2.x**.
- BLE și Wi-Fi împart antena pe ESP32: ESP-NOW poate pierde pachete când BLE e activ. Acceptabil,
  pentru că locațiile se retrimit periodic.

## Legătura dintre gateway-uri: ESP-NOW

ESP-NOW este **doar stratul de legătură**: trimite un cadru către un vecin din rază. Nu are rutare.
Rutarea se implementează în firmware, peste ESP-NOW (analogie: ESP-NOW = cablul Ethernet, OSPF rulează deasupra).

Constrângeri de respectat:
- toate gateway-urile pe **același canal Wi-Fi** (`ESPNOW_CHANNEL`, implicit 1);
- max **250 B** pe cadru;
- max **20 de peeri unicast** per nod (suficient pentru 3–8 vecini);
- **broadcast nu are ACK/retransmitere; unicast are** → datele merg unicast, hop cu hop.

## Protocolul de rutare: link-state, OLSR simplificat (DECIS)

Nu există un protocol standard gata făcut peste ESP-NOW (bibliotecile existente fac flooding sau arbori;
ESP-WIFI-MESH și painlessMesh nu folosesc ESP-NOW). Se scrie un protocol propriu, inspirat din OLSR.

Fiecare gateway cunoaște **toată topologia** și are drum spre **oricare alt gateway** (ca în OSPF).
Funcționează bine pentru că gateway-urile sunt fixe, deci topologia se schimbă rar.

Trei tipuri de mesaje:

1. **HELLO** – broadcast la 2–3 s, doar către vecinii direcți, fără retransmitere.
   Conține: ID-ul nodului + vecinii pe care îi aude și calitatea legăturii.
   Vecin fără HELLO ~10 s → legătură considerată moartă.
2. **LSA** (Link State Advertisement) – flooding în toată rețeaua, cu număr de secvență + deduplicare.
   Conține: ID, versiune, lista vecinilor cu costul fiecărei legături.
   Se trimite la schimbare + reîmprospătare la câteva minute.
   Fiecare nod rulează **Dijkstra** pe harta adunată → tabelă de rutare (destinație → next hop).
3. **DATA** – **unicast** hop cu hop: sursă, destinație, TTL, payload criptat.

Metrica legăturii: **ETX** (Expected Transmission Count), calculat din rata de HELLO-uri primite
față de cele așteptate. Mai fiabil decât RSSI singur.

Avantaj important: link-state dă fiecărui nod **lista completă a gateway-urilor active** – exact ce
îi trebuie consistent hashing-ului.

Atenție la cele două planuri:
- **plan de control** (HELLO, LSA): LSA-urile merg prin flooding – e necesar, fiindcă din ele se construiește
  tabela de rutare, și e ieftin, fiindcă sunt rare (doar la schimbare + reîmprospătare la minute);
- **plan de date** (locațiile): NICIODATĂ flooding, doar unicast pe tabela de rutare, direct spre casa grupului.

Variante respinse:
- **Flooding pentru date**: OK pentru demo pe 2–5 plăci, NU scalează
  (fiecare pachet retransmis de toate cele ~200 de noduri).
- **OLSR clasic pur (RFC 3626)**: TC periodic la 5 s și MPR sunt gândite pentru noduri mobile; alege drumul
  după hop-uri, nu după ETX. Alternativă discutată, nedecisă: OLSR clasic cu MPR + extensia ETX (ca olsrd),
  sau OLSRv2 (RFC 7181), dacă se vrea conformitate cu standardul și potrivire 1:1 cu simularea ns-3.
- **B.A.T.M.A.N. / distance-vector**: nu dă lista completă de gateway-uri.
- **Arbore spre o rădăcină centrală (tip RPL) + registru central**: rădăcina devine bottleneck.

## Unde stau datele: gateway de casă prin consistent hashing (DECIS)

Fiecare grup de prieteni are un **gateway de casă**, calculat local de orice nod:

```
casa(grup) = primul nod de pe inel cu hash >= hash(grupId)
```

- Hash FNV-1a, **16 noduri virtuale** per gateway, inelul construit din lista de gateway-uri active (din link-state).
- Flux: telefonul A se conectează la G7 → G7 trimite locația criptată spre casa grupului (ex. G143)
  pe cel mai scurt drum → G143 o salvează și răspunde cu locațiile celorlalți membri → G7 → telefon.
- **Nu există registru „telefon → gateway”.** Schimbarea gateway-ului de către telefon nu costă nimic:
  următorul pachet pleacă de la noul gateway spre aceeași casă.
- Memoria și traficul sunt împărțite egal (~1/N din grupuri per gateway). Fără punct central de eșec.
- Dacă pică casa: inelul se recalculează și grupul trece pe următorul nod. Datele sunt **soft state**:
  se refac singure în cel mult un ciclu de update, fiindcă telefoanele retrimit periodic.
- Cost acceptat: pachetul face drumul până la casă și înapoi chiar dacă prietenul e la același gateway.
- Dacă rețeaua se rupe în bucăți, fiecare bucată își face propriul inel din nodurile pe care le vede.

## Partea telefon ↔ gateway (interfața cu rețeaua)

- Serviciu BLE **Nordic UART** (NUS): `6e400001-…` serviciu, `6e400002-…` RX (write), `6e400003-…` TX (notify).
  Toate gateway-urile au exact același GATT.
- **Fără pairing / fără securitate BLE.** Securitatea e la nivel de aplicație (criptare end-to-end).
- **Conexiuni scurte** (nu permanente): la fiecare 30–60 s telefonul scanează, alege gateway-ul,
  se conectează, scrie locația, primește răspunsul, se deconectează (< 3 s).
  Motiv: NimBLE pe ESP32 ține implicit 3 și maxim ~9 conexiuni simultane; cu ~150 telefoane/gateway
  conexiunile permanente nu merg.
- **Mod focus** (tap pe un prieten): cerere de update rapid (3–5 s, ~2 min) trimisă prin casa grupului.
  Telefonul prietenului o primește la următorul lui ciclu, deci primul update poate întârzia un ciclu.
- Alegerea gateway-ului: scor = −pierdere + 10·log10(rata anunțuri) − k·încărcare − penalizare eșecuri,
  unde pierdere = puterea de emisie anunțată de gateway − RSSI median.
  Gateway-ul pune în manufacturer data: ID (2 B), putere emisie (1 B), încărcare (1 B).
  **Un anunț e gateway doar dacă are exact 4 B după `FF FF`** (altfel poate fi semnalul unui telefon).

### Protocolul binar (cum e implementat în firmware și în aplicația de test)

Toate valorile little endian. Implementat în aplicația finală în `app/.../protocol/` (R2).

- Cereri pe RX:
  - `0x01 LOC`: `0x01 | gid(8) | mid(4) | blob(0–48)` (13 + 46 = 59 B cu blob criptat; 31 B necriptat în aplicația de test)
  - `0x02 FOCUS`: `0x02 | gid(8) | mid(4) | mid_prieten(4)` – exact 17 B; locația proprie nu se salvează.
- Răspunsuri pe TX (telefonul negociază MTU 247):
  - `0x81 MEMBRI`: `0x81 | part(1) | ultim(1) | focusSec(2) | n(1) | n × { mid(4) | vârstă_sec(2) | len(1) | blob[len] }`.
    Fără număr total de părți: se adună până la `ultim = 1`. Telefonul nu apare în listă.
    Membrii fără update de 3 min nu mai apar. O parte are cel mult ~227 B de intrări
    (≈ 9 membri cu blob de 18 B în clar; 4 cu blob criptat de 46 B).
    *Plafonul fix presupune MTU 247 – pe iPhone nu încape; vezi „Platforma iOS → MTU”.*
  - `0x82 EROARE`: `0x82 | cod(1)`: 1 casa inaccesibilă, 2 casa n-a răspuns în 3 s, 3 cadru invalid, 4 gateway ocupat.
- Advertising: UUID NUS + manufacturer data `FF FF | id(2) | putere_dBm(int8) | încărcare(uint8)`
  (încărcare = cereri/minut, plafonată la 255); scan response: numele `FestGW-XXXX`.
  Interval de advertising fix: 100 ms (mai multe citiri RSSI pentru mediană).
- **Poziția gateway-ului**, în scan response, ca **service data** UUID16 `0xFFF0` (valoare de test), 10 B:
  `lat(int32, grade×10⁷) | lon(int32, grade×10⁷) | h(uint8, decimetri) | versiune_hartă(uint8)`. Lipsește dacă
  poziția nu e setată. Nu e manufacturer data, pentru că Android păstrează o singură intrare per ID de companie
  (`FF FF` e deja în advertising). Telefonul o citește la scanare (scanarea `LOW_LATENCY` e activă), fără conectare.
  Se setează o dată, la montare: `P <lat> <lon> [h_m]` (prin BLE: `P <pin> ...`, PIN din `ADMIN_PIN`), salvată în
  NVS; `M <n>` = versiunea hărții. Citită în aplicația finală de `protocol/GatewayPosition` (branch `rares/indoor-pos`).
- `gid` = primii 8 B din SHA-256 al cheii de grup din QR (opaci pentru gateway). `mid` = 4 B aleatori,
  generați o dată la instalare (niciodată 0). Detalii: „Securitate”.
- Blob (opac pentru gateway), format curent, **18 B (DECIS 12.12)**:
  `mid(4) | lat(int32, grade×10⁷) | lon(int32, grade×10⁷) | timestamp(uint32, s Unix) | precizie(uint16, metri)`.
  Cu AES-GCM: `nonce(12) | text criptat(18) | tag(16)` = 46 B (sub plafonul de 48).
- Telefonul: timeout 4 s; renunță la gateway-ul curent imediat dacă nu mai apare la scanare sau
  dacă conectarea a eșuat; eroarea 4 → încearcă alt gateway; erorile 1/2/3 nu se rezolvă schimbând gateway-ul.
- Interval: 30–60 s; 3–5 s cât timp răspunsul are `focusSec > 0` sau cât timp telefonul însuși a pornit un FOCUS (2 min).

### Precizia GPS și cercul de incertitudine (DECIS 12.12)

Blob-ul include precizia locației, ca harta să arate un cerc cu atât mai mare cu cât locația e mai nesigură.
Motiv: în interior GPS-ul a raportat ±11 … ±71 m, iar aplicația afișa 38 m între telefoane aflate alături.

- **Câmpul:** `precizie(uint16, metri)`, ultimii 2 B ai blob-ului. Pe Android vine din `Location.getAccuracy()`
  (raza la ~68% încredere), rotunjită **în sus**. `0xFFFF` = precizie necunoscută. Pe iOS: `horizontalAccuracy`
  negativ → `0xFFFF`.
- **Firmware-ul nu se schimbă:** blob-ul e opac pentru gateway, iar 46 B criptat încap în `blob(0–48)`.
- **Capacitatea nu se schimbă:** în `0x81` încap tot ~9 membri pe parte în clar, 4 criptat la MTU 247 și 3 la MTU 185.
- **Compatibilitate:** recunoaștere după lungime. După decriptare, 16 B = formatul vechi (precizie necunoscută),
  18 B = formatul nou.
- **Poziție veche (DECIS 12.12):** `timestamp` din blob = **ora poziției** (`Location.time`), nu ora trimiterii.
  Vechimea poziției (ceas monoton): ≤ 30 s → precizia GPS neschimbată; 30 s – 5 min → precizia GPS + ⌈1,4 m/s × vechime⌉
  (plafonat la `0xFFFE`); peste 5 min → `0xFFFF`. Fără nicio poziție → `0x01` cu blob gol (nu poziție simulată).
- **Cercul pe hartă (Miruna):** raza = precizia în metri, pe stratul hărții (se scalează cu zoom-ul).
  Opțional, cercul crește cu vechimea locației: `raza = precizie + 1,4 m/s × vârstă_sec`.
  Precizie necunoscută → doar punctul, fără cerc (sau cerc punctat de dimensiune fixă).
- **Implementat (12.12):** în aplicația de test (afișează „±X m”, iar „aproape (sub ~X m)” când distanța e mai mică
  decât suma preciziilor; testat pe telefoane, `> LOC 31 B`) și în `protocol/LocationBlob` din aplicația finală.
- Variantă păstrată pentru mai târziu, dacă mai trebuie câmpuri: blob tot de 16 B, cu `mid` scos din blob și pus
  ca AAD în AES-GCM, iar în locul lui `precizie(1) | sursă(1) | rezervat(2)`. Cere actualizarea tuturor
  telefoanelor deodată.

### Histerezis la schimbarea gateway-ului (anti ping-pong)

Telefonul **nu trece pe alt gateway doar pentru că a ieșit mai bun la o singură scanare**. În mulțime, RSSI-ul
fluctuează cu ±5–10 dB de la un pachet la altul (corpuri, reflexii), așa că un telefon aflat la granița dintre
două gateway-uri ar sări între ele la fiecare ciclu (ping-pong): conectări ratate, baterie consumată, trafic inutil.

Regula (reparată 12.12): telefonul rămâne pe gateway-ul curent până când acesta e depășit cu **cel puțin 5 dB**
de **oricare** alt gateway, la **două scanări consecutive** – câștigătorul poate fi diferit între cele două scanări;
atunci trece pe cel mai bun din ultima scanare. La **≥ 15 dB** trece imediat. RSSI-ul folosit în scor e **mediana**
citirilor din fereastra de scanare (2 s), nu ultima valoare.

```
dacă max(scor alții) ≥ scor(curent) + 15 dB                    → schimbă imediat pe cel mai bun
dacă max(scor alții) ≥ scor(curent) + 5 dB  la 2 scanări la rând → schimbă pe cel mai bun din ultima scanare
altfel                                                          → rămâi pe gateway-ul curent
```

Bug-ul vechi (în aplicația de test și în `alex/hackaton`): seria număra doar scanările cu **același** câștigător.
Când telefonul se mișcă, câștigătorul alternează și telefonul rămânea pe gateway-ul slab
(văzut pe Huawei: −58 dBm cu alte două gateway-uri la −45). Reparat în aplicația finală (R4, cu teste).

Excepții, când telefonul schimbă imediat, fără histerezis:
- conectarea la gateway-ul curent a eșuat (încearcă direct următorul din clasament);
  la **status 133** se face întâi o reîncercare pe același gateway după ~300 ms (nu intră în cele 3 încercări);
- gateway-ul curent nu mai apare la **2 scanări la rând** (decis 12.12, după testul pe plăci: Huawei prinde
  puține anunțuri și o placă „dispărea” fals la o singură scanare). Dacă placa a dispărut de fapt, conectarea
  eșuează la prima încercare și se aplică excepția de mai sus, deci costul e mic.

Pragul de 5 dB e un punct de pornire: se ajustează după testele în mulțime. Mai mare = mai puține schimbări,
dar telefonul rămâne mai mult pe un gateway suboptim; mai mic = reacție mai rapidă, dar risc de ping-pong.

Observații din teste (NOU): cu o fereastră de 1,5 s, Android a raportat uneori doar 1–3 anunțuri per gateway,
iar termenul `10·log10(rată)` sărea cu ±5 dB între scanări → ping-pong de 2 ori în 20 s chiar cu histerezis.
Rezolvat în aplicația de test cu **fereastră de 2 s** (10–25 de anunțuri per gateway) și **rata mediată
exponențial între scanări** (0,6·vechi + 0,4·nou). Atenție și la limita Android: **max 5 porniri de scanare
în 30 s** (pe aplicație, nu pe ecran), a 6-a e ignorată în tăcere → în mod focus scanarea rămâne pornită între cicluri.

## Securitate

Implementat în aplicația finală în `app/.../crypto/` (R3, 12.12). Aplicația de test NU criptează.

- **Cheia grupului**: 32 B aleatori (SecureRandom), transmisă prin QR când prietenii se adaugă.
- **Format QR:** `festmesh:g1:<cheia în base64url fără padding>[:<nume grup, URL-encoded>]`.
  Numele e doar afișat. `g1` = versiunea formatului; alt prefix sau altă versiune → refuzat.
  Invitația demo a Mirunei (`festmesh-demo:v1:…`) se înlocuiește cu acest format la ecranul de grup (A3).
- **`gid`** = SHA-256(cheie)[0..8]. Vector de test: cheia `00 01 … 1F` → `gid = 630dcd2966c43366`,
  QR = `festmesh:g1:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8` (verificat independent).
- **Cheia de criptare** e derivată separat: HKDF-SHA256(cheie, salt gol, info = `"festmesh blob v1"`), 32 B.
- **Criptarea blob-ului:** AES-256-GCM, nonce aleator de 12 B, tag 16 B, **AAD = `gid(8) | mid(4)`** →
  blob-ul nu poate fi mutat pe alt membru sau în alt grup. 18 B în clar → 46 B criptat.
  `open` întoarce null la alt grup, alt `mid`, octet modificat sau lungime greșită.
- Gateway-urile văd doar un ID de grup anonim și octeți criptați.
- Neacoperit (acceptat pentru hackathon): cheia stocată necriptat în SharedPreferences, fără rotirea cheii,
  `gid`/`mid` fixe în semnalul telefonului (vezi „Relee → Confidențialitate”).

## Starea actuală a firmware-ului (actualizat 10.12.2026)

`src/main.cpp`, același cod pe toate plăcile, fără configurare (opțional `NODE_ID`):
- nume BLE `FestGW-XXXX` din ultimii 2 octeți ai MAC-ului;
- **HELLO** la ~2,5 s (±300 ms), **ETX** = 1/(df·dr) pe fereastră de 10 HELLO-uri, vecin mort după 10 s;
- **LSA** cu flooding + dedup după secvență (`boot << 16 | contor`), la schimbare (min 2 s), la schimbări de cost
  > 30% (min 10 s) și reîmprospătare la 3 min; sincronizarea bazei LSA către vecinii noi; **Dijkstra**;
- **DATA unicast** hop cu hop, TTL 32;
- **casa grupului**: inel FNV-1a cu 16 noduri virtuale, intrări soft state (3 min), focus 2 min;
- NUS cu conexiuni scurte (închise după 10 s), protocolul binar de mai sus, timeout cerere 3 s, max 8 cereri în curs;
- advertising cu manufacturer data (id, putere, încărcare);
- mod text pentru teste (`L`, `F`, `S`, `X <id>` pentru simularea nodurilor din afara razei);
- (12.12) poziția gateway-ului în NVS + scan response (`P`, `M`, service data `0xFFF0`), advertising la 100 ms;
- callback-urile BLE / ESP-NOW doar pun în cozi FreeRTOS; procesarea e în `loop()`.

Ce NU e implementat încă: releele (`0x03 SIGHT` / `0x83`), fixul de MTU.
Criptarea și blob-ul de 18 B nu cer modificări în firmware (blob-ul e opac).

Neconcordanță cunoscută: modul text calculează `gid = fnv64(nume grup)`, aplicația de test `gid = SHA-256(textul cheii)[0..8]`,
aplicația finală `gid = SHA-256(cheia de 32 B)[0..8]` → pentru F1 (Rareș), firmware-ul trebuie să dea același `gid` ca vectorul
de test din „Securitate”.

## Rezultate din simulări

Simulator interactiv în browser (aceleași algoritmi, radio aproximat după distanță) + ns-3 3.44
(802.11 ad-hoc, OLSR real, LogDistance exponent 3, sensibilitate tip ESP32; telefoanele modelate ca trafic la gateway).

- Rază calibrată în ns-3: **~100–110 m la 1 Mbps**, **~60–70 m la 24 Mbps** (exponent 3 e pesimist; cu vizibilitate directă e mai mult).
- **200 gateway-uri, 30.000 telefoane, update la 30 s, 1 Mbps: canal saturat**, doar ~8% din cereri primesc răspuns.
  → rata implicită ESP-NOW de 1 Mbps NU ajunge la scară mare.
- Aceeași configurație la **24 Mbps** (rulare scurtă, 10 s de trafic): ~73% dus-întors reușite, p95 ~1,6 s → încă aglomerat.
- Celelalte scenarii (24 Mbps cu 60 s, 100 și 300 de gateway-uri) nu s-au terminat – de rerulat.

Concluzii de aplicat: rată PHY mai mare (`esp_wifi_config_espnow_rate` / rate config per peer),
interval de update mai lung, eventual mai multe canale sau legături prin cablu în zonele centrale.

## Rezultate din teste reale – 10.12.2026 (NOU)

3 gateway-uri (C2F0, CA00, CAB4) pe birou, 2 telefoane Android (Huawei SNE-LX1 / Android 10, Samsung S23),
aplicația de test din `android-test/`.

| Măsurătoare | Valoare |
|---|---|
| Cicluri reușite (S23) | 39 / 39; 1 conectare eșuată, reîncercată imediat pe alt gateway |
| Erori 0x82 / timeout-uri | 0 / 0 |
| Conectare + MTU + notificări + cerere + răspuns | ~1,1–1,5 s |
| Răspunsul casei după scrierea cererii | 40–200 ms |
| Ciclu complet cu scanare de 2 s | ~3,2 s; ~1,1 s în mod focus (scanare continuă) |
| Fluctuația medianei RSSI între scanări, telefon nemișcat | 5–9 dB |
| Pierdere totală gateway → S23 la ~1–2 m | ~60 dB (+9 dBm emis, −51 dBm primit) |

Verificat cap-coadă: prietenul apare cu locația și distanța; FOCUS funcționează în ambele direcții
(vechimea locației prietenului scade de la ~30 s la ~6 s).

Probleme găsite:
- **GPS în interior**: precizie raportată ±11 … ±71 m → distanță afișată 38 m între telefoane aflate alături.
  Calculul e corect; coordonatele sunt greșite. Vezi „Localizare în interior” și „Precizia GPS și cercul de incertitudine”.
- **Aplicația în fundal**: EMUI (Huawei) a oprit trimiterea după stingerea ecranului.
  Aplicația finală are nevoie de foreground service (Android) / moduri de fundal (iOS) – R4, etapa B.

## Măsurători de rază – 12.12.2026, Irina (NOU)

Detalii: `docs/masuratori_raza.md`. Un ESP32 ridicat la ~1,5 m, afară, un telefon Android cu nRF Connect;
RSSI citit de pe grafic (±3 dB).

| Distanță | RSSI în mână | RSSI în buzunar | Observații |
|---|---|---|---|
| 1 m | ~−52 dBm | ~−56 dBm | |
| 18 m | ~−77 dBm | ~−76 dBm | în spatele unei ambulanțe |
| 43,5 m | ~−80 dBm | ~−83 dBm | pachete mai rare |
| 53,5 m | ~−88 dBm | ~−85…−90 dBm | conectarea se pierde aici |

- **n ≈ 1,7–2** afară (aproape de spațiul liber); valori de pornire pentru localizare: `P_1m ≈ −52 dBm`, `n ≈ 1,8`.
- **Prag de lucru −80 dBm** → distanța de lucru **~35–40 m afară, fără mulțime**; conectarea merge până la ~50 m.
- **Buzunarul pierde ~0–4 dB**, nu 20 dB cum s-a presupus. De reverificat cu spatele la placă.
- **Nemăsurat:** pierderea prin mulțime (cel mai mare risc rămas), diferențele între modele, interiorul.
- Propunere Irina pentru demo: 4 plăci ajung pentru comunicare într-o sală de ~50 × 50 m; pentru localizare,
  un pătrat de ~10 × 10 m în fața scenei, cu plăcile ridicate la ≥ 1,5 m.
- Coordonate reale ale sălii: **nu sunt necesare pentru demo** (distanțele ies corect din orice punct de ancorare
  comun); sunt necesare doar dacă harta e reală (Google Maps / OSM). Decizia: Radu + Miruna.

## Raza BLE, montarea și densitatea gateway-urilor (NOU)

„Bluetooth = 10 m” e un mit (clasa 2 de la Bluetooth clasic). Raza BLE vine din bugetul de legătură.

Notație: **[DS]** = datasheet, **[M]** = măsurat de noi, **[P]** = presupus, de verificat.

- Sensibilitate ESP32 BLE: **−97 dBm** [DS], definită la ~30% pachete pierdute.
- Prag de lucru: **−90 dBm** [P]; rezervă pentru fluctuații: **10 dB** [M: 5–9 dB]
  → semnalul **median** trebuie să fie **≥ −80 dBm** pentru conexiuni sigure [M: confirmat de măsurătorile din 12.12].
- Pierdere în spațiu liber la 2,44 GHz: `PL(d) = 40,2 + 10·n·log10(d)` dB; n = 2 în spațiu liber, 2,5–3,5 cu obstacole
  [M: n ≈ 1,7–2 afară, fără mulțime].
- Sensul critic e **telefon → gateway**: telefonul emite probabil 0…+10 dBm [P], gateway-ul +9 dBm.
  **Amplificarea emisiei gateway-ului nu ajută** (telefonul l-ar auzi, dar gateway-ul nu l-ar auzi înapoi).

Rază pentru telefon → gateway, telefon 0 dBm, antene 0 dB, n = 2, gateway sus (formula: `d = 10^((39,8 − L)/20)`):

| L = pierdere prin corpul purtătorului [P] | Rază |
|---|---|
| 0 dB | 98 m |
| 6 dB | 49 m |
| 12 dB | 25 m |
| 20 dB (buzunar) | 10 m |

**Atenție:** tabelul de mai sus e teoretic. Măsurat afară, fără mulțime: **~35–40 m** distanță de lucru, buzunarul
pierde doar ~0–4 dB (de reverificat). Pierderea prin mulțime rămâne nemăsurată.

Concluzii:
- **Înălțimea contează mai mult decât distanța.** Gateway la 8 m, telefon la 10 m de stâlp: distanța
  crește de la 10 la 12,8 m (+2 dB), dar semnalul trece doar prin ultimul ~1 m de mulțime în loc de 10–20 de
  corpuri (zeci de dB). Puncte de montare existente la festival: turnul FOH, turnurile de delay, stâlpi de
  lumini, schelele ecranelor, corturile.
- **Antenă externă** (ESP32-WROOM-32U / S3-WROOM-1U + antenă 2,4 GHz): câștigul se aplică în **ambele
  sensuri**, deci ajută exact sensul slab. +6 dB ≈ rază ×2 în spațiu liber. Limita UE: **20 dBm EIRP**
  (9 dBm + 9 dBi OK; la antene mai mari se scade puterea de emisie, câștigul la recepție rămâne).
  Antenele omni verticale emit slab direct în jos → pentru montaj sus, antene înclinate / panel spre public.
- În producție: chip BLE dedicat cu amplificator de recepție (ex. nRF52840 + FEM) pentru câțiva dB în plus.
- BLE Coded PHY (Long Range) respins: iPhone nu îl suportă, ESP32 clasic nici atât.
- **Densitatea gateway-urilor o dă capacitatea, nu doar raza.** Conexiune ~1,1 s [M], 3–9 conexiuni
  simultane → ~3–8 cereri/s → ~100–240 telefoane/gateway la 30 s. La 2–4 oameni/m² și 10% utilizatori [P]:
  un gateway acoperă ~400–750 m² → **~20–30 m** între gateway-uri în fața scenei; **~40–60 m** în zone rare
  (limitat de rază); legăturile ESP-NOW dintre gateway-uri (~100 m) nu sunt limita.

## Localizare în interior după gateway-uri – DECIS, etapa 1 implementată (12.12)

GPS-ul în interior are 20–70 m eroare (măsurat: ±56–71 m pe Huawei). Gateway-urile sunt fixe, cu poziții
cunoscute → telefonul își poate estima poziția din RSSI-ul pe care îl măsoară oricum la scanare.

**Cine calculează și pe unde circulă (DECIS 12.12):** telefonul își calculează **singur** poziția, din pozițiile
gateway-urilor auzite (service data `0xFFF0`, fără conectare) și din RSSI. O trimite în **același blob de 18 B**
(lat, lon, timestamp, precizie), criptat, prin `0x01` la casa grupului. Prietenii o primesc ca pe o poziție GPS.
Motive: firmware-ul și protocolul nu se schimbă; gateway-urile nu află poziția nimănui (blob opac, criptat
cap-coadă); prietenul nu trebuie să cunoască gateway-urile din jurul meu.

**Etapa 1 – implementată (branch `rares/indoor-pos`), pentru demo:**
- Poziția = poziția gateway-ului cu RSSI-ul **median** cel mai puternic din fereastra de scanare de 2 s
  (minimum 3 anunțuri). Precizia (raza cercului) = distanța pe podea estimată din RSSI, minimum 2 m.
- Distanța pe podea: `r = √(d² − (h_placă − 1,2 m)²)`, 0 când telefonul e practic sub placă.
- Alegerea sursei, la fiecare ciclu: GPS dacă e proaspăt (≤ 30 s) și are precizie < 10 m; altfel poziția din
  gateway-uri, dacă e mai nouă de 2 min (cercul crește cu 1,4 m/s după 30 s, ca la GPS); altfel GPS-ul vechi.
  Harta proprie arată exact ce s-a trimis.
- Un pachet fără scan response nu șterge poziția deja știută a gateway-ului.
- Log (`adb logcat -s FestMesh`): `cel mai apropiat gateway: FestGW-XXXX, ~X m` și `pozitie din gateway ...: precizie ±X m`.
- Eroarea de poziție = distanța reală până la cea mai apropiată placă: lângă o placă ~0–2 m; în sala de demo
  (plăci la (5,2), (15,2), (15,8), (5,8) m) cel mult ~6 m, la mijloc. **La demo: prietenii lângă plăci diferite,
  telefoanele în mână** (în buzunar corpul scade semnalul cu 10–20 dB, iar distanța estimată iese de câteva ori mai mare).

**Etapa 2 – doar dacă e timp:** trilaterare (cele mai mici pătrate ponderate, Gauss–Newton, ponderi 1/r²) cu
≥ 3 plăci; 2 plăci → punctul de pe segment; 1 placă → ca în etapa 1. Se schimbă doar `IndoorLocator.locate()`.
Câștigul e în zonele dintre plăci (~2–4 m față de ~3–6 m); e mai sensibilă la calibrare decât etapa 1.

**Coordonatele plăcilor în sală (releveu):** un singur punct GPS A afară, lângă ușă (media a 3 citiri la ±5 m
sau mai bine), apoi totul cu ruleta față de colțul O de lângă ușă:
- θ = direcția de la O spre ușă, în grade față de nord, în sensul acelor de ceas, luată de pe satelit (nu cu busola);
- se notează în ce parte e sala, privind de la O spre ușă (s = +1 dreapta, −1 stânga);
- a = A → prag (perpendicular pe perete), b = prag → colțul O; pentru fiecare placă: ID, x (de-a lungul
  peretelui cu ușa), y (perpendicular), h;
- conversia (Δx = x − b, Δy = y + a): `dN = Δx·cos θ − s·Δy·sin θ`, `dE = Δx·sin θ + s·Δy·cos θ`,
  `lat = lat_A + dN/111320`, `lon = lon_A + dE/(111320·cos lat_A)` → comanda `P <lat> <lon> <h>` pe fiecare placă.

**Calibrare în sală:** RSSI median la 1 m și la 10 m de o placă → `P_1m = RSSI_1m`, `n = (RSSI_1m − RSSI_10m)/10`;
valorile se schimbă în `IndoorLocator.Params`.

Detaliile de mai jos sunt modelul general (și pentru etapa 2):

- Distanță: `d = 10^((P_1m − RSSI_median) / (10·n))`, cu `P_1m` și `n` calibrate (telefonul la 1 m și la 10 m de o placă).
  Valori de pornire măsurate afară: `P_1m ≈ −52 dBm`, `n ≈ 1,8`; în sală trebuie recalibrate.
- Poziție: cele mai mici pătrate ponderate (gateway-urile apropiate contează mai mult), filtrată (Kalman / EWMA).
- Sursa: GPS dacă precizia < ~10 m, altfel estimarea din gateway-uri.
- Așteptat: **2–4 m** în interiorul poligonului format de gateway-uri, la ≤ ~10 m de ele; 5–8 m la margini.
  Eroarea crește cu distanța (±40–60% din distanță la ±5 dB zgomot), deci pentru localizare gateway-urile
  trebuie să fie dese (~10 m), spre deosebire de comunicare.
- Diferențe între modele de telefon de 3–6 dB → calibrare per telefon (10 s, la 1 m de o placă).
- Validare: puncte marcate pe podea la poziții cunoscute → eroare medie măsurată, pentru juriu.
- Dacă se adoptă, estimarea din gateway-uri trimite în câmpul `precizie` al blob-ului tot o rază la ~68% încredere,
  ca cercul de pe hartă să însemne același lucru.

## Relee: detecție colaborativă, ca la Find My – PROPUNERE, implementat experimental (NOU)

**Stare 12.12:** Irina a implementat semnalul telefonului, releele și radarul **în aplicația de test**
(branch `irina/r7-relee`, ecranele „Relee debug” și „Radar”; 24 de unit teste, lint fără erori). Nu e încă în `main`.
Firmware-ul nu suportă încă `0x03` (răspunde probabil cu `0x82` cod 3). De confirmat de Rareș: formatul `0x03`/`0x83`.
Înainte de merge: testul telefon–telefon (S23 + Huawei: 1/5/10 m, buzunar, ecranul stins) și o rulare pe plăci.
De verificat: `neverForLocation` pe `BLUETOOTH_SCAN` poate ascunde semnalele telefoanelor din scanare.

**Ce schimbă:** decizia „Telefoanele NU sunt noduri de rețea / nu există P2P”. **De ce:** un telefon în
buzunar, în mijlocul mulțimii, poate rămâne în afara razei oricărui gateway, iar gateway-urile nu pot fi
montate oriunde. (Măsurătorile din 12.12 arată că afară, fără mulțime, raza e ~35–40 m; releele sunt
justificate doar de pierderea prin mulțime, încă nemăsurată.)

**Ce NU schimbă:** telefoanele **nu rutează nimic**, nu se conectează între ele și nu trimit pachete unul
altuia. Tot traficul de date rămâne telefon → gateway → casa grupului. Formulare propusă pentru regulă:
„Telefoanele NU sunt noduri de rețea și nu rutează nimic. Excepție: emit un semnal BLE pasiv, iar alte
telefoane pot raporta că l-au auzit.”
Auzirea semnalului nu cere gateway; **livrarea observației cere un gateway** (direct sau mai târziu, „pe picioare”).
Fără niciun gateway rămâne doar radarul.

Mecanism (un singur salt):
1. Fiecare telefon emite permanent un **semnal BLE mic** (advertising neconectabil) cu identitatea lui.
2. Toate telefoanele scanează oricum după gateway-uri; notează și semnalele altor telefoane (`gid`, `mid`, RSSI, momentul).
3. La ciclul lui normal, telefonul-releu atașează **câteva observații** (max 3, cele mai recente / cele mai puternice).
4. Casa grupului observat salvează „membrul M văzut lângă poziția releului, la RSSI X, acum T s”,
   marcat **prin releu**. O locație directă mai nouă are prioritate.
5. **Cărarea observației**: dacă releul nu are gateway în rază, păstrează observația ~2 min și o trimite
   când ajunge el lângă un gateway (ca Find My).

De ce un singur salt: fiecare salt în plus adaugă ~±10 m eroare de poziție, iar numărul de mesaje crește
exponențial (fiecare telefon aude 15–30 de altele). Extensie posibilă, **nu pentru prima versiune**: al doilea
salt cu TTL = 2, retransmis doar de telefoanele fără gateway, o singură observație per semnal, expirare 1–2 min.

Format:
- **Semnalul telefonului – ales pentru acum (12.12, lucrăm doar pe Android; de confirmat de Rareș):**
  manufacturer data `FF FF | 0xFB (marcaj „telefon”) | gid(8) | mid(4)` = 15 B (încape în 31 B cu flags).
  Gateway-urile au doar 4 B după `FF FF` → se deosebesc după lungime + marcaj.
  Avantaj față de formatul compatibil iPhone: firmware-ul nu trebuie să calculeze casa din `gid6`.
  Dacă vine iOS: vezi „Platforma iOS → Semnalul telefonului”.
- **Cerere nouă `0x03 SIGHT`** (în aceeași conexiune, după 0x01):
  `0x03 | n(1) | n × { gid(8) | mid(4) | rssi(int8) | vârstă_sec(uint16) } | blob_releu(0–48)`,
  unde `blob_releu` = locația releului. Gateway-ul trimite câte un DATA către casa fiecărui `gid` observat.
  Răspuns: `0x83 | acceptate(1)`. La integrare: cadrul care vine după `0x03` merge la releu (nu la ciclul
  normal) și are nevoie de timeout.
- **Marcarea în 0x81**: bitul 7 din `len` = 1 → intrare prin releu (`len` real ≤ 48 încape în 7 biți).
  Aplicația o afișează ca „poziție aproximativă, prin releu, ±10 m”.

Probleme de rezolvat:
- **Confidențialitate**: un `gid`/`mid` fix în semnal permite urmărirea unei persoane cu orice scanner.
  În producție: ID rotit la câteva minute, derivat din cheia grupului. Rutarea spre casă trebuie atunci
  regândită (casa nu mai poate fi derivată din ID-ul rotit fără cheie) – deschis.
- Locația releului ajunge, necriptată pentru grupul observat, la casa acelui grup (inerent, ca la Find My).
- În aplicația de test, `gid` din semnal vine din textul cheii; la mutarea în aplicația finală se folosește `GroupKey.gid` (R3).
- **iOS**: nu permite manufacturer data în advertising (doar nume local + UUID-uri de serviciu) și limitează
  puternic advertising-ul în fundal. Android: fără probleme. Detalii și variante: „Platforma iOS – OPȚIONAL”.

### Radar (căutarea în ultimii metri) – PROPUNERE, implementat experimental (NOU)

Folosește **același semnal** al telefonului; nu cere nimic de la gateway-uri. Telefonul care caută ascultă
direct semnalul prietenului și afișează puterea + tendința (te apropii / te depărtezi), cu bip/vibrație.
Direcție aproximativă: rotire 360° cu telefonul în față – corpul blochează semnalul din spate.
Motive: precizia hărții (±5–10 m) nu ajunge într-o mulțime (10 m ≈ 50–100 de oameni); merge fără rețea;
e și testul care confirmă că telefoanele se aud între ele (premisa releelor).

**Limită importantă (12.12):** într-o mulțime densă, corpul tău blochează spatele, iar mulțimea blochează fața.
Estimare [P] la 10 m: ~−60 dBm în aer liber, −10…−20 dB buzunar, −10…−30 dB câțiva oameni între voi →
−80 … −110 dBm, la limita auzului (~−90 dBm). Deci radarul e sigur doar **pe ultimii ~5 m**, în zone mai rare
sau **cu telefoanele ridicate** deasupra capetelor. E bonus (P2), nu se prezintă juriului ca „te găsește oriunde”.
Radarul se oprește când ieși din ecran (`onStop`). Test de făcut: 10 m cu linie liberă, apoi cu 3–4 colegi între
telefoane, apoi un telefon în buzunar, apoi ambele ridicate.

## Platforma iOS – OPȚIONAL (NOU, 11.12.2026)

> **Momentan se lucrează doar pe Android (12.12).** Secțiunea rămâne pentru mai târziu.
> Codul Swift îl scrie Claude după specificația din acest fișier; echipa compilează în Xcode,
> rulează pe iPhone și trimite înapoi erorile de compilare și logurile.

Precondiții:
- **Mac + Xcode + iPhone fizic** (simulatorul iOS nu are Bluetooth).
- Cont Apple gratuit ajunge pentru instalarea pe propriul telefon; aplicația expiră după **7 zile** →
  reinstalată chiar înainte de prezentare. Pe iPhone trebuie activat **Developer Mode** (cere repornire).
- `Info.plist`: `UIBackgroundModes` = `bluetooth-central`, `NSBluetoothAlwaysUsageDescription`.

### Ce poate și ce nu poate iPhone-ul

| Rol | iPhone | Observații |
|---|---|---|
| Client normal (telefon → gateway, `0x01`/`0x02`) | da | ca Android, cu fixul de MTU de mai jos |
| Releu (aude semnalele Android și trimite `0x03`) | da | în prim-plan normal; în fundal doar după UUID-uri cunoscute, mai rar |
| Radar (ascultă direct semnalul prietenului) | da, în prim-plan | prietenul trebuie să fie pe Android |
| Emițător (să fie auzit de alții) | **nu, în fundal** | vezi mai jos |

De ce iPhone-ul nu poate emite semnalul în fundal: iOS nu permite manufacturer data, iar în fundal mută
UUID-urile de serviciu într-o zonă „overflow” cu format nedocumentat, pe care o găsește doar alt iPhone care
caută exact acel UUID. Variante pentru producție, **nedecise**:
1. **Gateway-ul (sau un Android) recunoaște tiparul fix din overflow și se conectează scurt la iPhone**
   ca să citească ID-ul dintr-o caracteristică GATT (așa a făcut aplicația NHS). Dacă se conectează un
   Android, e o conexiune telefon–telefon → schimbă regula „fără P2P”. Risc: tiparul se schimbă dacă și
   alte aplicații de pe iPhone fac advertising în fundal.
2. **Biblioteca Herald** (open source, făcută pentru contact tracing): Android-urile transmit payload-urile
   între iPhone-uri; detecția directă iPhone–iPhone se bazează pe un comportament iOS nedocumentat
   (monitorizare locație + beacon ranging) → risc să se strice la actualizări iOS.
3. **Brățări BLE de la organizator** – cea mai robustă; potrivită cu modelul B2B (festivalurile dau deja
   brățări). Gateway-urile aud brățara direct, fără releu; la încheietură pierde mai puțin prin corp; putere
   de emisie cunoscută → ajută localizarea. Costuri: brățara (câțiva euro [P]), bateria, legarea de grup (QR pe brățară).

Pentru hackathon: semnalul pasiv se demonstrează pe Android. Juriului i se spune deschis limita iOS și soluția
din producție (varianta 3, eventual + 1).

### Semnalul telefonului în format compatibil cu iPhone – variantă pentru mai târziu

iPhone-ul din fundal găsește doar pachete cu un **UUID de serviciu** cunoscut (diferit de NUS, generat cu
`uuidgen`). Un UUID de 128 biți ocupă 18 B din 31, deci formatul `0xFB` (15 B de date) nu încape.
Fiecare câmp din advertising e `lungime(1) | tip(1) | date`:

```
11 07 <UUID semnal telefon, 16 B>      = 18 B   07 = listă completă de UUID-uri de 128 biți
0B FF  FF FF  <gid6> <mid2>            = 12 B   FF = manufacturer data; FF FF = ID companie de test
                                total   30 B   fără flags (advertising neconectabil)
```

- Marcajul `0xFB` dispare (îl înlocuiește UUID-ul); `gid` scurtat la **6 B**, `mid` la **2 B**.
- Consecințe în firmware: casa grupului se calculează din **primii 6 B ai `gid`** peste tot (inclusiv la
  `0x01`). Intrările din `0x03 SIGHT` devin `gid6(6) | mid2(2) | rssi(int8) | vârstă_sec(uint16)` = 11 B.
- Ce se schimbă la trecerea de la `0xFB`: construirea pachetului, citirea lui la scanare și calculul casei în firmware.
- Android (emițător): `setConnectable(false)`, `ADVERTISE_MODE_BALANCED` (~250 ms), `ADVERTISE_TX_POWER_HIGH`,
  fără nume, fără putere TX, în foreground service.
- iOS (releu): `scanForPeripherals(withServices: [UUID semnal, UUID NUS])` – în fundal scanarea cu `nil` nu
  returnează nimic; duplicatele sunt comasate → scanarea repornită la fiecare ciclu.

### MTU – fix necesar în firmware înainte de iOS

Aplicația iOS **nu poate cere MTU 247**; iOS îl negociază singur (adesea ~185 → 182 B pe notificare).
Părțile `0x81` de ~227 B de intrări nu ar încăpea într-o notificare → răspunsuri trunchiate.

Fix (doar în firmware; protocolul nu se schimbă, Android neafectat):
- la construirea răspunsului: `maxPayload = getPeerMTU(conn) − 3`, din care **6 B antet**
  (`0x81 | part | ultim | focusSec(2) | n`); intrările (`7 + len` B fiecare) se adaugă cât încap;
- cu blob criptat de 46 B (53 B/intrare): 4 membri/parte la MTU 247, 3 la MTU 185;
- grup fără alți membri → o parte goală cu `ultim = 1` (telefonul primește mereu răspuns);
- buffer de 256 B; verificat rezultatul `notify()` (coada NimBLE se poate umple la mai multe părți la rând);
  numele exact `getPeerMTU` de verificat în NimBLE 2.x.
- Test fără iPhone: aplicația Android cu `requestMtu(185)` și `requestMtu(100)`, 5–6 membri în grup.

Respins pentru hackathon: rescrierea într-un framework cross-platform (ex. Flutter) – ar reface aplicația
Android care merge; emiterea semnalului cere oricum cod nativ pe Android, iar limitele iOS rămân.

## Probleme deschise / pași următori

1. Măsurat raza reală BLE **într-o mulțime** – cel mai mare risc al proiectului. Afară, fără mulțime: făcut
   (Irina, 12.12: ~35–40 m, buzunar 0–4 dB). Rămân: pierderea prin mulțime, buzunarul cu spatele la placă,
   interiorul, alt model de telefon.
2. ~~Implementat protocolul link-state + consistent hashing~~ (făcut); de testat pe 3 ESP-uri în linie
   (ESP1 și ESP3 să nu se vadă direct – comanda `X <id>`), plus căderea casei grupului (timp de refacere).
3. Rerulat scenariile ns-3 rămase; testat rate PHY și intervale.
4. **R4 (Radu, în lucru):** serviciul real în aplicația finală – etapa A (ciclul cu aplicația deschisă, test pe
   3 plăci cu 2 telefoane cu aplicația finală), apoi etapa B (foreground service, ecran stins, Huawei).
5. Capacitatea canalului în zona centrală (trafic de tranzit mai mare).
6. Releele (`0x03`) și radarul: implementate experimental (Irina); de făcut testul telefon–telefon, confirmarea
   formatului de către Rareș, `0x03` în firmware, apoi mutarea în aplicația finală (cu `GroupKey.gid`).
7. F1 (Rareș): aliniat `gid` în modul text cu vectorul de test (`630dcd2966c43366` pentru cheia `00..1F`).
8. ~~Decis dacă blob-ul include precizia GPS~~ – **DECIS și implementat 12.12** (aplicația de test + `protocol/`).
   Rămâne: cercul pe hartă în aplicația finală (Miruna).
9. Fixul de MTU în firmware (`0x81` împărțit după MTU-ul negociat) – necesar doar pentru iOS.
10. ~~Decis formatul semnalului telefonului~~ – **ales `0xFB` (doar Android) pe 12.12**, de confirmat de Rareș.
11. (OPȚIONAL) Aplicația iOS – vezi „Platforma iOS”.
12. (NOU) Ecranul de grup (A3, Alex) trece de la invitația demo `festmesh-demo:v1` la `festmesh:g1` (`GroupKey.toQr/parseQr`).
13. (NOU) Harta: reală (Google Maps / OSM, cere coordonatele sălii) sau schematică (merge cu orice ancoră) – Radu + Miruna.
14. (NOU) Poziția în interior, etapa 1 (`rares/indoor-pos`): compilat și instalat de cineva cu SDK 37, comenzile `P`
    pe plăci din releveu, calibrare `P_1m`/`n` în sală, test cu 2 telefoane + punctele de control de pe podea;
    apoi PR spre `main`. Etapa 2 (trilaterare) doar dacă rămâne timp.

## Pentru pitch

„Rutare link-state inspirată din OLSR, cu metrică ETX, peste ESP-NOW, plus distribuirea grupurilor prin
consistent hashing – fără punct central de eșec. Telefoanele se conectează scurt, prin BLE, la cel mai apropiat gateway.
Locațiile sunt criptate end-to-end (AES-GCM, cheia grupului prin QR): gateway-urile nu văd unde e nimeni.”

(Dacă releele și radarul sunt adoptate:) „Gateway-urile montate sus acoperă mulțimea; unde nu ajung,
telefoanele din jur raportează că te-au auzit, ca la Find My – fără ca telefoanele să devină routere.
Pe ultimii metri, radarul te ghidează direct spre prieten.”
Răspuns pregătit la „de ce nu mesh între telefoane?”: după 2 salturi poziția are ±20 m eroare, iar numărul de
mesaje crește exponențial cu fiecare salt.
(Dacă juriul întreabă de iPhone:) „iOS nu lasă aplicațiile să emită date în fundal – de aceea în
producție semnalul vine de la brățara festivalului, iar iPhone-ul rămâne client și releu.”
