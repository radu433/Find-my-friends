# Măsurători rază BLE – 12.12.2026 (Irina)

## Setup
- ESP32 cu firmware-ul de demo (`hackaton-hardware`, apare ca **FMF-GW1**), ridicat la ~1,5 m, afară, alimentat din power bank.
- Un singur telefon Android, aplicația nRF Connect (Scanner → graficul RSSI + CONNECT).
- Valorile RSSI sunt citite de pe grafice, deci aproximative (±3 dB).

## Rezultate

| Distanță | RSSI în mână | RSSI în buzunar | Observații |
|---|---|---|---|
| 1 m | ~−52 dBm | ~−56 dBm | |
| 18 m | ~−77 dBm | ~−76 dBm | în spatele unei ambulanțe (obstacol) |
| 43,5 m | ~−80 dBm | ~−83 dBm | pachete mai rare |
| 53,5 m | ~−88 dBm | ~−85…−90 dBm | pachete la 2–10 s; în mână **conectarea se pierde aici** |

- Conectarea (CONNECT) merge până la **~50 m** cu telefonul în mână. Advertising-ul se vede și mai departe.
- Distanțele din buzunar sunt presupuse aceleași ca în mână.

## Concluzii
1. **Exponentul de propagare n ≈ 1,7–2** (aproape de spațiul liber). Afară, raza e mult peste estimarea pesimistă din CLAUDE.md.
2. **Valori de pornire pentru localizare:** `P_1m ≈ −52 dBm`, `n ≈ 1,8`, în formula `d = 10^((P_1m − RSSI) / (10·n))`.
   Înăuntru, `n` va fi diferit din cauza reflexiilor, așa că trebuie recalibrat în sală.
3. **Prag de lucru: −80 dBm.** Sub el, pachetele devin rare și conectarea e nesigură, deci distanța de lucru este **~35–40 m afară, fără mulțime**.
4. **Buzunarul pierde ~0–4 dB**, mult sub cei 20 dB presupuși în CLAUDE.md. Atenție: s-ar putea să fi fost cu fața spre placă. De verificat cu spatele la placă.
5. Releele rămân justificate doar prin **pierderea prin mulțime**, care nu a fost măsurată.

## Ce NU arată testul
- Pierderea prin mulțime (10–20 de corpuri). Rămâne cel mai mare risc.
- Diferențele între modele de telefon (s-a testat doar unul).
- Conectarea din buzunar la distanțe mari.
- Comportamentul în interior (reflexii de la pereți).

## Câte ESP-uri și unde, într-o sală de ~50 × 50 m
Presupunere: sala are ~50 m pe latură, iar scena e la mijlocul unei laturi.

**Doar pentru comunicare** (telefon → gateway): cu rază de lucru ~35 m, ar ajunge **4 plăci** în centrele celor 4 sferturi, la ~(12,5 m; 12,5 m) de colțuri, adică ~25 m între ele. Orice punct din sală e la ≤ ~18 m de o placă.
Plăcile se aud ușor între ele prin ESP-NOW (~100 m), deci nu e o limită.

**Pentru localizare** e nevoie de altceva. Doc-ul cere plăci dese, la **~10 m** între ele, pentru o eroare de 2–4 m. Cu doar 4 plăci, nu se poate localiza bine toată sala. Recomandare pentru demo:
- Plăcile într-un **pătrat de ~10 × 10 m în fața scenei**, ridicate la ≥ 1,5 m. De exemplu, cu originea (0,0) la mijlocul marginii scenei și axa y spre public: (−5, 2), (5, 2), (−5, 12), (5, 12).
- Telefoanele de demo și punctele de test marcate pe podea **în interiorul** pătratului.
- Comunicarea merge oricum în toată sala, pentru că raza e de ~35 m.
- Dacă aveți mai multe plăci, extindeți grila tot din 10 în 10 m.

## Mai trebuie coordonatele de la intrare?
**Pentru demo, nu.** Blob-ul trimite lat/lon, dar distanța dintre prieteni iese corect din orice punct de ancorare, chiar și unul aproximativ, dacă toate telefoanele folosesc același punct. Aplicația poate transforma metrii din sală în lat/lon pornind de la o coordonată fixă oarecare (de exemplu, cea a clădirii din Google Maps).
**Sunt necesare doar** dacă aplicația afișează prietenii pe o hartă reală (Google Maps / OSM) și vreți ca punctele să cadă exact în clădire. Decizia e la Radu (R3/R4) și Miruna (A4).
