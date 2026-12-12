# Find My Friends Offline

Find My Friends Offline este o soluție de partajare a locației care îi ajută pe participanții la festivaluri să-și găsească prietenii chiar și fără semnal la telefon sau acces la internet.

La festivalurile mari, rețelele mobile se suprasolicită adesea, iar aplicațiile obișnuite de comunicare și partajare a locației pot funcționa cu întreruperi. Soluția noastră abordează această problemă combinând GPS, Bluetooth Low Energy (BLE) și comunicația prin ESP-NOW.

Fiecare telefon își determină poziția prin GPS și o transmite prin Bluetooth către cel mai apropiat gateway ESP32. O rețea de gateway-uri instalate pe întreaga suprafață a festivalului distribuie datele de localizare, astfel încât utilizatorii să poată vedea poziția prietenilor pe o hartă interactivă disponibilă offline.

Soluția urmărește să îmbunătățească siguranța participanților, să ajute grupurile să rămână în contact și să le ofere participanților o experiență mai plăcută la festival. Organizatorii pot integra această tehnologie în aplicațiile lor oficiale.

Pentru MVP, ne propunem o eroare mediană de poziționare în aer liber de cel mult 5 metri, o latență de la un capăt la altul a sistemului de sub 10 secunde și actualizări ale poziției la fiecare 1–2 secunde în modul de căutare activă.

Prin eliminarea dependenței de rețelele mobile, Find My Friends Offline își propune să facă evenimentele de amploare mai sigure și mai plăcute și să-i ajute pe participanți să rămână în legătură chiar și atunci când conexiunea la internet se întrerupe.

FestMesh este un prototip Android de hackathon care te ajută să-ți găsești prietenii la festivaluri și la alte evenimente aglomerate. Creezi un grup, îi inviți printr-un cod QR și vezi unde au fost localizați ultima dată, cât de departe sunt și cât de recentă este poziția afișată. Telefoanele fac schimb de poziții prin puncte de acces ESP32, folosind Bluetooth Low Energy (BLE). Schimbul de date funcționează local, fără un server online.

## Ce poți face în aplicație

| Funcție | Cum o folosești |
| --- | --- |
| **Grup și invitații QR** | Alegi opțional un nume, creezi grupul și arăți codul QR prietenilor. Ei pot intra în grup scanând invitația din aplicație. |
| **Listă și hartă schematică** | Vezi poziția ta și ultimele poziții primite de la prieteni. Lista arată distanța estimată și vechimea poziției, iar harta indică precizia disponibilă prin cercuri. |
| **FOCUS** | Alegi un prieten pentru a trece temporar la un ritm mai rapid de actualizare. În timpul celor două minute de FOCUS, pauza dintre cicluri scade de la aproximativ 30 de secunde la aproximativ 4 secunde. |
| **Actualizări cu ecranul stins** | Serviciul Android din prim-plan poate continua schimbul de poziții. Poți opri actualizările din aplicație sau din notificarea serviciului, când aceasta este afișată. |
| **Mod demo** | Alegi **Deschide lista demo** pentru a încerca lista, harta și FOCUS cu poziții simulate, inclusiv pe emulator. |

## Cum circulă o poziție

1. Telefonul citește coordonatele și precizia disponibile prin serviciile de localizare Android. Dacă poziția proprie este disponibilă, aplicația poate calcula distanța până la prieteni.
2. Aplicația caută gateway-uri compatibile prin BLE. La alegerea unui gateway, ține cont de semnal, frecvența anunțurilor, încărcare și conexiunile eșuate recent. Preferă gateway-ul folosit anterior când diferențele de scor sunt mici și poate încerca un altul dacă apar erori.
3. Telefonul se conectează prin serviciul BLE Nordic UART (NUS) și trimite un mesaj cu identificatorii grupului și membrului și, când are o poziție disponibilă, cu datele de localizare criptate.
4. Gateway-ul trimite înapoi pozițiile disponibile pentru grup. Telefonul reasamblează răspunsul, decriptează pozițiile și actualizează interfața. O poziție poate rămâne vizibilă până la aproximativ trei minute fără o actualizare nouă, cu vechimea afișată în listă.

Codul QR conține cheia grupului, așa că distribuie-l doar persoanelor pe care vrei să le inviți. Aplicația derivă din ea o cheie pentru criptarea pozițiilor cu AES-256-GCM. Gateway-ul poate vedea identificatorii și momentul actualizărilor. În prototip, cheia de grup este stocată necriptat în preferințele locale ale aplicației, iar schimbarea cheii se face creând un grup nou.

## Cum ar putea fi folosit la un festival

### Acoperire și capacitate

1. **Începem cu o singură zonă.** Pentru un pilot într-un spațiu de aproximativ 50 × 50 m, putem porni de la patru gateway-uri montate sus, câte unul în fiecare sfert, plus două unități de rezervă. În testul din proiect, raza de lucru estimată a fost de 35–40 m în aer liber, fără mulțime, cu un singur telefon. Înainte de extindere, măsurăm acoperirea în timpul unui eveniment, inclusiv în public, lângă structuri metalice și la trecerea dintre zone. [Măsurătorile BLE din proiect](docs/masuratori_raza.md)
2. **Dimensionăm separat traficul.** Numărul de gateway-uri depinde și de câte telefoane folosesc FestMesh simultan în fiecare zonă. De exemplu, cu 500 de telefoane active într-o zonă, dintre care 10% în FOCUS, ritmurile de 30 s și 4 s înseamnă aproximativ 28 de cicluri solicitate pe secundă în total, înainte de reîncercări. Aceasta este o estimare de trafic. Măsurăm câte schimburi reușește un gateway pe secundă, cât de vechi ajung să fie pozițiile la vârf de trafic și ce se întâmplă dacă o placă se oprește. Dacă apar întârzieri, putem adăuga gateway-uri în punctele aglomerate și adapta frecvența actualizărilor la încărcare.
3. **Legăm zonele.** Telefoanele continuă să vorbească prin BLE cu gateway-urile din apropiere. Între gateway-uri, putem testa ESP-NOW pentru clustere mici, apoi folosi rețeaua locală a organizatorului, prin Ethernet sau Wi-Fi dedicat, pentru a transmite pozițiile criptate între scene, intrări și zonele de mâncare. Extinderea cere firmware care sincronizează ultimele poziții între zone și indicatori de stare pentru echipa tehnică. Schimbul de poziții poate rămâne în rețeaua locală a festivalului. [Documentația Espressif pentru ESP-NOW](https://docs.espressif.com/projects/esp-idf/en/stable/esp32/api-reference/network/esp_now.html)

Aceste măsurători dimensionează **comunicația**. Precizia poziției depinde în continuare de localizarea telefonului. Pentru întâlniri în spații acoperite, putem testa ulterior afișarea zonei sau a unui reper, cu măsurători dedicate în fiecare locație.

### Buget orientativ

Estimare în lei pentru un kit de prototip. Costurile depind de montaj, de accesul la alimentare și de echipamentele pe care festivalul le are deja.

| Componentă | Lei / gateway |
| --- | ---: |
| Placă ESP32 cu BLE | 40–65 |
| Carcasă și protecție pentru montaj | 10–25 |
| Cablu USB și alimentator | 15–40 |
| Elemente de prindere și etichetare | 10–20 |
| **Total cu alimentare disponibilă** | **75–150** |
| Baterie externă de rezervă, dacă e necesară | +60–100 |

Repere de preț pentru [placa ESP32](https://www.drot.ro/platforma-arduino/1581-placa-de-dezvoltare-esp32-devkitv1-30pin-usb-micro.html), [carcasă](https://www.dedeman.ro/ro/doza-derivatie-comtec-aparent-ip65-110-x-110-x-74-mm/p/1071561) și [baterie externă](https://altex.ro/baterie-externa-promate-bolt-10pd-10000mah-2xusb-c-1xusb-a-albastru/cpd/AISBOLT10PDBL/). Celelalte sume sunt alocări de buget.

| Scenariu de achiziție | Kituri, inclusiv rezerve | Echipamente cu alimentare disponibilă | Echipamente cu baterie la fiecare kit |
| --- | ---: | ---: | ---: |
| Pilot într-o zonă | 6 | 450–900 lei | 810–1.500 lei |
| Extindere în mai multe zone | 30 | 2.250–4.500 lei | 4.050–7.500 lei |
| Instalare pe un amplasament mai mare | 100 | 7.500–15.000 lei | 13.500–25.000 lei |

Cele 30 și 100 de kituri sunt exemple de buget. Numărul necesar se stabilește după planul amplasamentului și testele de acoperire și capacitate. Bugetul complet mai include rețeaua și alimentarea de pe teren, transportul, montajul, demontajul, suportul în timpul evenimentului și dezvoltarea firmware-ului. Autonomia pe baterie se măsoară cu configurația folosită la festival.

### Beneficii pentru participanți și organizatori

- **Pentru participanți**, ultima poziție cunoscută, distanța estimată și vechimea actualizării îi ajută să decidă unde să se întâlnească, inclusiv când datele mobile sunt lente. Invitația prin QR permite formarea unui grup fără cont și fără număr de telefon.
- **Pentru organizatori**, FestMesh poate fi oferit ca serviciu opțional în zonele unde grupurile se despart frecvent. Kitul poate fi montat treptat și reutilizat la alte ediții. Organizatorul poate monitoriza disponibilitatea și încărcarea gateway-urilor fără să decripteze pozițiile grupurilor.
- **Pentru evaluarea pilotului**, urmărim proporția actualizărilor reușite, vechimea pozițiilor în orele de vârf și timpul necesar membrilor unui grup să se regăsească, pe trasee testate cu și fără aplicație.

## Pornire rapidă

1. Deschide rădăcina repository-ului în **Android Studio**, unde se află fișierul `settings.gradle.kts`.
2. Instalează **Android SDK Platform 37** din SDK Manager, selectează un **Gradle JDK 17** compatibil și sincronizează proiectul cu Gradle. Aplicația se instalează pe Android 7.0 (API 24) sau mai nou. [Compatibilitatea Android Gradle Plugin 9.2](https://developer.android.com/build/releases/agp-9-2-0-release-notes)
3. Alege configurația **app**, selectează un emulator sau un telefon Android și apasă **Run**.
4. În FestMesh, treci de ecranul **Permisiuni**, apoi alege **Deschide lista demo** pentru a vedea interfața cu date simulate.

### Test cu două telefoane și un gateway

Ai nevoie de două telefoane Android cu BLE și de cel puțin un ESP32 aflat în rază, cu firmware compatibil cu protocolul FestMesh. Repository-ul conține aplicațiile Android, iar firmware-ul se pregătește separat.

1. Instalează FestMesh pe ambele telefoane. Activează Bluetooth și serviciile de localizare, acordă permisiunea pentru locație precisă și, unde apare, permisiunea **Dispozitive din apropiere**.
2. Pe primul telefon apasă **Creează grup**. Pe al doilea apasă **Intră în grup** și scanează codul QR afișat pe primul.
3. Deschide **Vezi prietenii** pe primul telefon. După ce ambele telefoane obțin o poziție și o schimbă prin gateway, verifică distanța și vechimea poziției din listă. Selectează **Hartă** pentru a vedea pozițiile și cercurile de precizie.
4. Apasă **FOCUS** lângă un prieten pentru a încerca actualizările rapide. Pentru starea gateway-ului și diagnosticarea conexiunii, consultă ecranul **Prieteni** sau rulează `adb logcat -s FestMesh` cu un singur dispozitiv conectat.

## Structura proiectului

Aplicația principală este scrisă în **Kotlin** și folosește **Jetpack Compose** și **Material 3**. Interfața urmărește pozițiile și starea conexiunii prin `StateFlow` din `FriendsViewModel`.

| Director | Conținut |
| --- | --- |
| [`app/`](app/) | Aplicația principală FestMesh, cu identificatorul Android `ro.festmesh.app`. |
| [`app/…/ui/`](app/src/main/java/ro/festmesh/app/ui/) | Ecranele de permisiuni, grup, listă și hartă. |
| [`app/…/runtime/`](app/src/main/java/ro/festmesh/app/runtime/) | Ciclul de comunicare cu gateway-ul, localizarea și serviciul din prim-plan. |
| [`app/…/ble/`](app/src/main/java/ro/festmesh/app/ble/) și [`app/…/service/`](app/src/main/java/ro/festmesh/app/service/) | Scanarea și conexiunea BLE, selecția gateway-ului, temporizarea ciclurilor și prelucrarea pozițiilor primite. |
| [`app/…/data/`](app/src/main/java/ro/festmesh/app/data/) | Datele reale și cele simulate, modelele pentru interfață și stocarea locală a grupului. |
| [`app/…/protocol/`](app/src/main/java/ro/festmesh/app/protocol/README.md) și [`app/…/crypto/`](app/src/main/java/ro/festmesh/app/crypto/README.md) | Formatul mesajelor BLE, invitațiile QR, derivarea cheilor și criptarea pozițiilor. |
| [`android-test/`](android-test/) | Proiect Android separat pentru teste cu gateway-ul și prototipurile **Relee debug** și **Radar**. |
| [`android-test-r1/`](android-test-r1/) | Versiune de test restructurată pe pachete, cu ecrane de diagnostic pentru permisiuni și ciclul BLE. |
| [`docs/`](docs/masuratori_raza.md) | Măsurători experimentale ale razei BLE, realizate afară cu un ESP32 și un telefon. |

Radarul și emisia semnalelor între telefoane pentru relee se pot încerca în [proiectul de test](android-test/app/src/main/java/ro/fmf/test/relay/README.md). În aplicația principală, harta și lista pot marca o poziție primită prin releu atunci când răspunsul gateway-ului o indică. Harta este schematică, iar precizia pozițiilor reale depinde de localizarea furnizată de telefon și de vechimea datelor.

## Compilare și teste

Din rădăcina proiectului, pe macOS sau Linux:

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Pe Windows, în PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

APK-ul de debug se găsește în `app/build/outputs/apk/debug/app-debug.apk`. Testele unitare rulează fără emulator și acoperă protocolul binar, criptarea și regulile de selecție și actualizare prin gateway.
