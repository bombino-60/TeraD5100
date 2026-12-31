# TeraD5100e — Emulatore del lettore Tera D5100 (app Android + ricevitore USB virtuale Windows)

Emulatore completo del lettore **Tera D5100 — 2D Lettore Barcode** basato sul manuale utente
**TR-UM017-IT-ZQ Ver.02.1.04** (allegato `D1eQw-k4u2L.pdf`, 70 pagine).

| Componente | File | Cos'è |
|---|---|---|
| **App Android** | `dist/TeraD5100.apk` | Il "lettore": schermata principale con il **mirino** (anteprima fotocamera per inquadrare) e il pulsante **GRILLETTO** che attiva la lettura sulla stessa fotocamera; elabora comandi/dati e torna al mirino in attesa del prossimo tocco. |
| **Ricevitore USB virtuale** | `dist/TeraD5100-Ricevitore.exe` | Il "dongle ricevitore" sul PC: dialoga con l'app (TCP 51700 / UDP 51701), mostra a video **cosa è stato letto nella forma esatta inviata al PC** e digita i codici nella finestra attiva come una tastiera USB HID. |
| **Catalogo comandi** | `commands/tera-d5100-commands.json` | Tutti i **217 codici di configurazione** del manuale (decodificati dai barcode Code 128 del PDF) con etichetta, gruppo, azione, campo e valore. |
| **Comandi per la pistola** | `dist/TeraD5100-comandi-pistola.pdf` | PDF A4 (3 pagine) con i **codici a barre Code 128** da scansionare sulla pistola reale per ottenere lo stesso output dell'emulatore (anche su `http://<IP-del-PC>:8080/TeraD5100-comandi-pistola.pdf`). |
| **Sorgenti** | `android/`, `windows/`, `tools/`, `tests/` | Java (app + core puro), C# 5 WinForms (ricevitore), script di build e test. |

### Screenshot

| App – schermata principale (mirino, GRILLETTO, Invia al PC / Cancella memoria) | App – menu a panino ☰ | App – Monitor |
|---|---|---|
| ![Riepilogo](docs/screenshots/app-riepilogo.png) | ![Menu](docs/screenshots/app-menu.png) | ![Monitor](docs/screenshots/app-monitor.png) |

| App – MEMORIA con rimozione ✕ | App – CRONOLOGIA espansa | Mirino con scansione attiva |
|---|---|---|
| ![Memoria](docs/screenshots/app-memoria.png) | ![Cronologia](docs/screenshots/app-cronologia.png) | ![Scansione attiva](docs/screenshots/app-scansione.png) |

| App – aggancio del codice (riquadro verde + pillola) | App – sezione Scanner avanzato |
|---|---|
| ![Aggancio](docs/screenshots/app-aggancio.png) | ![Scanner avanzato](docs/screenshots/app-scanner-avanzato.png) |

| App – dettaglio codice in MEMORIA (codice, data di produzione, data di scadenza, lotto) |
|---|
| ![Dettaglio GS1](docs/screenshots/app-dettaglio-gs1.png) |

Ricevitore Windows (display, storico, registro, COM virtuale):

![Ricevitore](docs/screenshots/ricevitore-exe.png)

---

## 1. Come funziona

```
  TABLET ANDROID (TeraD5100.apk)                         PC WINDOWS (TeraD5100-Ricevitore.exe)
 ┌───────────────────────────────────┐                  ┌──────────────────────────────────────────────┐
 │  Riepilogo                        │   Wi-Fi /        │  Ricevitore USB virtuale                     │
 │  ┌─────────────────────────────┐  │   tethering USB  │  ┌────────────────────────────────────────┐  │
 │  │  GRILLETTO (pulsante)       │  │   TCP 51700      │  │ DISPLAY: ultima lettura, forma esatta  │  │
 │  │      ↓                       │  │   JSON per riga  │  │ con escape (\r \n \t \xNN) + HEX       │  │
 │  │  Fotocamera → ZXing         │  │ ◄──────────────► │  └────────────────────────────────────────┘  │
 │  │      ↓ codice + formato     │  │   UDP 51701      │  Tastiera HID virtuale (SendInput)           │
 │  │  Motore TeraEngine          │  │   discovery      │  → digita nella finestra attiva del PC       │
 │  │  (comandi manuale, formato) │  │                  │  (Blocco note, CRI Magazzino, qualsiasi app) │
 │  └─────────────────────────────┘  │                  └──────────────────────────────────────────────┘
 │  Torna al riepilogo, in attesa    │
 │  del prossimo click sul grilletto │
 └───────────────────────────────────┘
```

- L'app si comporta come il **lettore**; l'exe come il **ricevitore 2,4 GHz** in dotazione, ma invece del
  segnale radio usa la rete locale (Wi-Fi, hotspot del telefono o **tethering USB** del telefono).
- Il PC "vede" i codici come se fossero digitati da una tastiera USB (HID): nessun driver da installare,
  funziona con qualunque programma (Blocco note, Excel, CRI Magazzino, ecc.).
- Il ricevitore si trova da solo: l'app manda un broadcast UDP `TERAD5100_DISCOVER` sulla porta 51701,
  l'exe risponde con nome del PC e porta; in alternativa si inseriscono IP e porta a mano.
- Più tablet possono collegarsi; il ricevitore serve un dispositivo alla volta (il più recente).

---

## 2. Installazione e primo uso

### Tablet
1. Copia `dist/TeraD5100.apk` sul tablet (o `adb install -r dist/TeraD5100.apk`) e installalo
   (consenti "origini sconosciute" se richiesto). Richiede Android 7.0+ (API 24); package `it.terad5100`.
2. Al primo avvio concede il permesso **Fotocamera**.
3. Avvia `TeraD5100-Ricevitore.exe` sul PC (Windows 10/11, .NET Framework 4.x già presente).
   Se Windows Firewall chiede l'accesso, consenti sulle **reti private**.
4. Tablet e PC sulla stessa rete (Wi-Fi, hotspot del tablet o tethering USB). L'app trova il ricevitore
   da sola e mostra in alto `Collegato · NOMEPC · IP:51700`. In alternativa tocca la riga di stato per
   aprire il dialogo di collegamento (IP/porta, "Cerca in rete", "Collega", "Disconnetti").
5. Inquadra il codice nel **mirino** (anteprima fotocamera, solo per posizionare) e tocca **GRILLETTO**: parte la lettura sulla stessa fotocamera. Appena letto, l'app
   elabora il codice e **torna alla schermata di riepilogo**, in attesa di un nuovo click.

### Altri telefoni: download dell'APK via Wi-Fi
Sul PC, dalla cartella del progetto: `node tools\serve-apk.mjs --port 8080` (oppure in background, resta attivo).
Dal browser del telefono (stessa rete Wi-Fi del PC) apri **`http://<IP-del-PC>:8080/`** (qui: `http://192.168.1.39:8080/`),
tocca **Scarica TeraD5100.apk**, apri il file e consenti l'installazione da origini sconosciute.
Nella stessa pagina c'è **Comandi per la pistola (PDF)**: contiene i barcode Code 128 da scansionare sulla
pistola reale (Predefinito di fabbrica, Data Matrix ON `66B791`, Sostituzione GS OFF `%%SpecCodeEE`,
Terminatore LF & CR `%%SpecCode9E`, Codice ID OFF `A8E7A0`, Conversione OFF `%%SpecCodeA5`, Tempo reale
`%%SpecCode10`, 2.4G `%%SpecCodeA8`, Layout US `%%SpecCode40`). File locale: `dist/TeraD5100-comandi-pistola.pdf`.
La pagina mostra anche gli indirizzi alternativi del PC e le istruzioni. Se il Windows Firewall chiede l'accesso
per `node.exe` o per `TeraD5100-Ricevitore.exe`, consentire sulle reti private.

### PC
- Avvia `TeraD5100-Ricevitore.exe` (opzioni: `--port N` porta TCP, default 51700 con discovery su N+1;
  `--no-hid` solo display, senza digitare; `--hid` forza la digitazione).
- Apri il programma di destinazione (es. Blocco note o CRI Magazzino), **clicca nel campo** e invia una
  lettura dal tablet: il testo compare nel campo e nell'ultima lettura dell'exe.
- Se la finestra del ricevitore è in primo piano l'exe **non digita** (per non scrivere su sé stesso):
  l'esito lo indica chiaramente. La spunta **Emulazione tastiera USB (HID)** attiva/disattiva la digitazione.

---

## 3. Schermata principale dell'app

Disposizione (dall'alto in basso), pensata per inquadrare prima e leggere al tocco:

- **Intestazione**: pulsante **☰** (menu a panino), titolo, **LED** di stato e **batteria**.
  - il **LED** è l'unico indicatore di collegamento: **blu fisso** = collegato al ricevitore,
    **blu lampeggiante** = accoppiamento in corso, verde scuro = non collegato; lampeggi **verdi** =
    conferma/errore di ogni lettura (1 volta ok, 2 comandi, 3 errore). Non c'è più la riga «Collegato a …».
  - **batteria** simulata (100% − 1% ogni 25 scansioni riuscite; tieni premuto il badge per riportarla al 100%).
- **Mirino**: anteprima della fotocamera (4:3, lato massimo 1024 px, in pratica 960×720 NV21, **zoom
  1,5× sempre attivo**, messa a fuoco continua + rifocalizzazione all'avvio e ogni 3 s durante la lettura)
  con angoli arancioni: serve a
  **inquadrare il codice senza scansionare**, solo per posizionare il dispositivo. Finché la scansione
  non è attiva i frame del mirino **non vengono decodificati** (nessuna lettura, nessun beep).
  La fotocamera si apre all'avvio (permesso richiesto al primo avvio), resta **la stessa** finché l'app
  è in primo piano e si libera quando l'app va in background. Se non è disponibile il mirino mostra il
  motivo (tocca per riprovare); senza permesso, tocca il mirino per concederlo.
- **GRILLETTO** (piccolo, **sotto** il mirino): attiva/disattiva la **scansione sulla stessa fotocamera
  del mirino** — nessuna riapertura, quindi **stesso preview, stesso zoom e stessa inquadratura** tra
  posizionamento e lettura. Quando la scansione è attiva compaiono la pillola ambra
  «● SCANSIONE ATTIVA — inquadra il codice» e la linea di scansione animata; **la torcia non si accende più automaticamente**: si comanda dal pulsante anteriore
  **Luce ON / Luce OFF** in alto a destra nel mirino (se supportata dalla fotocamera) e resta
  nello stato scelto anche avviando o terminando la scansione; i frame vengono decodificati
  con ZXing: 3 frame su 4 usano la rotazione primaria calcolata da `displayOrientation`, ogni 4° frame
  prova una delle altre 3 rotazioni come ripiego; formati lenti (PDF417, MaxiCode, GS1 DataBar, Aztec)
  ogni 3 frame; **Data Matrix inclinati**: se il simbolo non viene rilevato, ogni 3 frame la luminanza
  viene raddrizzata di ±10°/±14°/±20°/±28° (un angolo diverso a ogni tentativo) e si riprova la sola
  lettura Data Matrix (ZXing da solo fatica oltre ~10° di inclinazione); codici invertiti solo con
  `VIDREV2`. Appena un codice viene riconosciuto il mirino lo **aggancia** per ~0,65 s: disegna il
  **riquadro verde** attorno al codice (posizione ricavata dai `ResultPoint` di ZXing: i 3 finder
  pattern del QR formano il quadrilatero, i 2 estremi dei codici lineari un rettangolo), mostra la
  pillola verde «✓ QR agganciato · codice» (con il formato: QR, Data Matrix, Code 128, …) e vibra;
  poi l'emulatore elabora il codice (comando o dato) e la scansione si spegne da sola: si torna al
  mirino in sola anteprima, in attesa del prossimo tocco. Toccando di nuovo il pulsante durante la
  lettura si annulla. Sotto il pulsante un testo ricorda modalità e stato.
- **Schermo intero**: l'app copre tutto lo schermo, senza la barra di stato in alto (ora, batteria,
  notifiche) né la barra di navigazione in basso (tasti/gesture). Modalità *immersive sticky*
  (`FullScreen.java`): le barre compaiono solo per un attimo strisciando dal bordo e si nascondono di
  nuovo da sole; vale sia per la schermata principale sia per la sezione Scanner avanzato.
- **Chip modalità** (sotto il GRILLETTO): «Modalità: Tempo reale ⇄» (verde) o «Modalità: Memorizzazione ⇄»
  (ambra). Un tocco cambia modalità passando dagli stessi codici del manuale (`%%SpecCode10` /
  `%%SpecCode11`, con bip/LED e voce in cronologia) e **funziona sempre, anche senza ricevitore
  collegato**: in Tempo reale senza collegamento la trasmissione di un codice fallisce con 3 bip bassi,
  ma la modalità resta Tempo reale (non torna né resta bloccata in Memorizzazione).
- **Pulsanti ai lati del GRILLETTO**: a sinistra **Invia al PC** e a destra **Cancella memoria**.
  Simulano la scansione dei codici a barre di configurazione del manuale (come «Simula lettura»,
  formato `MANUAL`, con bip/LED e voce in cronologia):
  - **Invia al PC** = `%%SpecCode16` «Carica tutti i codici»: invia al ricevitore tutti i record in
    memoria (batch) **senza svuotare la memoria**;
  - **Cancella memoria** = `%%SpecCode18` «Cancella tutti i codici»: svuota la memoria senza trasmettere
    nulla al PC.
- **🔍 Scanner avanzato — più sensibile ›** (link sotto il GRILLETTO, e prima voce del menu ☰): apre una
  **sezione dedicata a schermo intero**, diversa dallo scanner di sistema del mirino, pensata per i codici
  difficili (Data Matrix UDI blu/piccoli/inclinati, QR piccoli, poco contrasto, luce non uniforme). Usa
  la fotocamera posteriore alla massima risoluzione fino a **1280 px** (4:3, es. 1280×960), zoom 1,5×,
  fuoco continuo e **torcia comandabile dal pulsante in alto a destra** (ON/OFF, spenta all'avvio). Il motore `SensitiveScanner` analizza
  ogni frame con: lettura rapida su tutto il frame; **zona sensibile** centrale (72%, riquadro azzurro)
  **ingrandita fino a 2×**; **normalizzazione del contrasto** (percentili 2%–98%); **contrasto + soglia
  adattiva locale** (immagine integrale); **raddrizzamento** del ROI di ±8°/±16°/±24° (2 angoli per
  passata); **estrazione diretta PURE_BARCODE** di Data Matrix/QR; formati estesi (PDF417, MaxiCode, GS1
  DataBar, Aztec); codici invertiti (se `VIDREV2`). La pillola in basso mostra la strategia in corso e
  il tempo; a lettura riuscita il riquadro diventa verde, appare «✓ QR agganciato · codice», e dopo
  ~0,65 s la sezione restituisce il codice al mirino, che lo elabora come sempre (comandi, memoria,
  invio al PC, cronologia). ✕ in alto a sinistra annulla e torna al mirino.
- **MEMORIA**: elenco dei codici in **memoria** (modalità memorizzazione, `%%SpecCode11`), con contatore
  `n / 4096`. **L'ultimo codice letto è in cima** (ordine dal più recente). A sinistra di ogni riga c'è
  la **quantità di articoli** (AI 37 se presente nel codice GS1, altrimenti la quantità impostata nel dettaglio, default **1**; per i codici non GS1 all'invio al PC il codice viene ripetuto per la quantità indicata), così si sa quanti
  articoli si inviano; toccando la riga si apre il dettaglio dove la quantità si può cambiare
  (sostituita se l'AI 37 c'è, aggiunta se manca). Poi codice, data/ora e formato, con la **✕** per
  rimuoverlo singolarmente. **Toccando una riga** si apre il
  «Dettaglio codice» con il codice decodificato e, dove presenti, **codice (GTIN), data di produzione,
  data di scadenza e lotto**: nient'altro (vedi §4.2.3). Vuota: «Nessun
  codice in memoria.». `Carica tutti i codici` (`%%SpecCode16`) invia i
  record al PC **senza svuotare la memoria** (i codici restano in memoria; si cancellano solo con la ✕
  o con `%%SpecCode18` «Cancella tutti i codici»).
- **CRONOLOGIA LETTURE**: **chiusa di default**; si apre toccando il titolo (chevron ▸/▾). Mostra le
  ultime 8 letture, **dalla più recente in cima** (pallino colorato per esito, ora, codice, forma inviata al PC), il link «Vedi tutte le
  N letture ▸» (fino a 40) e «Pulisci cronologia».
- **Menu a panino ☰**:
  - **Scanner avanzato** – apre la sezione dedicata ad alta sensibilità (vedi sopra);
  - **Monitor** – quadro completo: collegamento (stato, canale di uscita HID/COM), batteria, modalità,
    memoria, firmware, interfaccia, layout, terminatore, prefisso/suffisso, caratteri nascosti,
    conversione, ID/GS/timestamp, escape set, cicalino/vibrazione, timer sonno, scansione, Aimer/Luci,
    video/specchi ed elenco delle simbologie attive;
  - **Gestisci comunicazioni** – IP/porta del ricevitore, «Cerca in rete», «Collega», «Disconnetti»;
  - **Impostazioni** – elenco completo in sola lettura di tutte le 32 simbologie e 20 opzioni (si
    modificano solo scansionando i codici del manuale);
  - **Simula lettura** – inserimento manuale di un codice (formato `MANUAL`) per provare i comandi senza
    inquadrarli; è un codice di test: non riceve il prefisso Codice ID né le opzioni EAN/UPC.

Suoni: bip alto (trasmissione riuscita), 2 bip (conferma configurazione), bip da basso ad alto
(memorizzazione), 3 bip bassi (trasmissione non riuscita / memoria piena). Volume secondo
`Volume del cicalino`; vibrazione se `Vibrazione On`. L'esito di ogni lettura è segnalato da bip/LED e
resta nella cronologia.

---

## 4. Fedeltà al manuale Tera D5100

### 4.1 Comandi di configurazione (217 codici, tutti riconosciuti per testo, case-insensitive)

Il catalogo completo con codice → etichetta → azione è in `commands/tera-d5100-commands.json`
(genera `android/src/it/terad5100/core/CommandCatalog.java` con `tools/gen_catalog.py`).
I codici sono quelli stampati in Code 128 nel manuale, riletti dal PDF con `tools/extract_manual_codes.py`.

| Gruppo | Esempi (codice = funzione) |
|---|---|
| **Sistema** | `%%SpecCode93` Predefinito di fabbrica · `%%SpecCode39` Mostra versione firmware · `%%SpecCode99` Accoppiamento del ricevitore |
| **Modalità e memoria** | `%%SpecCode10` Tempo reale* · `%%SpecCode11` Memorizzazione · `%%SpecCode16` Carica tutti i codici · `%%SpecCode17` Record totali · `%%SpecCode18` Cancella tutti i codici · `%%SpecCode15` Livello batteria |
| **Interfaccia** | `%%SpecCodeA8` 2.4G Wireless* · `%%SpecCodeAE` USB-COM (COM virtuale) |
| **Feedback** | `%%SpecCode77` Vibrazione On · `%%SpecCode76` Vibrazione Off* |
| **Layout tastiera** | `%%SpecCode40` Stati Uniti* · `44` Italia · `41` Germania · `42` Francia · `43` Spagna · `49` Regno Unito · … (30 layout) |
| **Cicalino e sonno** | `94` Off · `95` Basso · `96` Medio · `97` Alto* · `30` 30 s* · `31` 1 min · … · `38` Immediatamente · `36` Mai |
| **Conversione e GS** | `A5` Off* · `A6` Inverti maiuscole/minuscole · `A4` Tutto maiuscolo · `A3` Tutto minuscolo · `EF` GS On · `EE` GS Off* |
| **Lettura e Codice ID** | `A8E7A1/A0` Codice ID On/Off* · `A86761/60` Specchio QR · `A7F7D1/D0` Specchio Data Matrix · `A6D871/70` Specchio tutte · `VIDREV0/2` Video all'indietro |
| **Simbologie** | `FFFEFD` tutte On · `FFFEFC` tutte Off · `FFFEFB/FA` 1D On/Off · `FFFEF9/F8` 2D On/Off · 32 coppie On/Off (es. `66C781/80` QR On*/Off, `667791/90` Code 128 On*/Off, `66B791/90` Data Matrix On/Off* — nell'emulatore On di default) |
| **Opzioni simbologia** | Codabar (`9EF882` nessun controllo*, `9EF880` valida e trasmetti, `6DD7D1/D0` start/stop), Code 11 (`6E67B0/B1` 1/2 cifre, `6DD791/90` trasmetti controllo), Code 39 (`9F6862/60/61`, `6687D1/D0` ASCII completo), EAN-8 (`6DF761/60`, `6DB781/80` → EAN-13), EAN-13 (`6DF781/80`), UPC-A (`6DB7D1/D0`, `6DB771/70`, `6DB7A1/A0` → EAN-13), UPC-E (`6DB7C1/C0`, `6DB791/90`, `6DB7B1/B0` → UPC-A), Addenda (`6787D1/D0`, `6787C1/C0`, `678791/90`, `A87781/80`) |
| **Terminatori** | `%%SpecCode9D` LF · `9C` CR · `A2` TAB · `9E` LF & CR* · `9F` Nessuno |
| **Prefisso/Suffisso** | `%%SpecCode9A` Add Prefix · `%%SpecCode9B` Add Suffix (+ caratteri Appendice: `%%20`–`%%7F` stampabili, `%%01`–`%%1F` di controllo, max 32) |
| **Caratteri nascosti** | `%%SpecCodeA0` Nascondi i primi · `%%SpecCodeA1` Nascondi gli ultimi · `%%01`–`%%10` = 1–16 cifre |
| **Timestamp** | `%%SpecCode1B` Mostra ora corrente · `C0` Off* · `C1` prima del codice · `C2` dopo il codice |
| **Escape** | `%%SpecCodeBA0000`–`BA0004` Set di caratteri di escape 0*–4 |
| **Scansione e sensore** | `TRIGPRE` attivata dal sensore · `TRIGMAN` innesco manuale* · `B67A61/65/610/615` sensibilità · `7EFD64…660` intervallo 200–3000 ms |
| **Luci e Aimer** | `B66771/70` Aimer On*/Off · `B66781/80` Luci Accese*/Spente |

`*` = impostazione predefinita di fabbrica (asterisco nel manuale). `%%SpecCode93` ripristina tutte le
impostazioni predefinite (memoria flash non modificata).

**Programmazione multi-passaggio** (come da manuale, pagg. 38–40):
- `Add Prefix` / `Add Suffix` → si scansionano i caratteri dell'Appendice (`%%20..%%7F`, `%%01..%%1F`),
  poi di nuovo `Add Prefix`/`Add Suffix` per confermare; `Add Prefix` seguito da `Add Suffix` conferma il
  primo e apre il secondo; un **codice normale** senza caratteri dell'Appendice **cancella** la
  configurazione in corso e viene poi elaborato normalmente. Dopo 20 s di inattività si esce dalla
  programmazione (il prefisso/suffisso in corso viene confermato).
- `Nascondi i primi/ultimi caratteri` → `%%01..%%10` (1–16 cifre); un codice normale senza cifre azzera
  l'impostazione e prosegue; stessa uscita automatica dopo 20 s.
- Un codice carattere `%%xx` senza programmazione attiva viene rifiutato (3 bip bassi).

### 4.2 Elaborazione dei codici dati (pipeline di uscita)

1. **Filtro simbologia**: se la simbologia letta è disabilitata il codice viene ignorato (come se il
   lettore non lo vedesse). La fotocamera tenta solo le simbologie abilitate (+ Code 128, sempre tentato
   perché i codici del manuale sono Code 128; i Code 128 dati vengono filtrati se `Codice 128` è Off).
2. **Opzioni EAN/UPC**: cifra di controllo/sistema, conversioni EAN-8→EAN-13, UPC-A→EAN-13,
   UPC-E→UPC-A (espansione standard), cifra di controllo UPC-E (default: 6 cifre centrali).
3. **Sostituzione GS**: Off* → il carattere GS (`0x1D`) viene rimosso; On → resta nel flusso (`\x1D`).
   **Nell'emulatore il default è Off** (come il manuale), così il carattere GS non viene mai trasmesso né
   mostrato; `%%SpecCodeEF` lo riattiva.
4. **Conversione tastiera**: Off*/Inverti/MAIUSCOLO/minuscolo sui caratteri del codice.
5. **Nascondi primi/ultimi N** caratteri.
6. **Codice ID** (se On): prefisso con il carattere della tabella "Codice carta ID" (pagg. 35–36):
   Code 128 `j`, Code 39 `b`, Code 93 `i`, Codabar `a`, EAN-13 `d`, EAN-8 `D`, UPC-A `c`, UPC-E `E`,
   ITF `e`, QR `s`, Data Matrix `w`, Aztec `z`, PDF417 `r`, MaxiCode `x`, RSS-14 `y`, RSS Exp `}`.
7. **Timestamp** (se impostato): `yyyy-MM-dd HH:mm:ss` prima o dopo il codice (con uno spazio).
8. **Prefisso + codice + suffisso** personalizzati (i caratteri di controllo 1–31 sono emessi secondo il
   **set di escape** scelto, vedi 4.3).
9. **Terminatore** (LF, CR, TAB, LF & CR* → `\r\n`, Nessuno). Nell'app il default è **LF & CR**
   (`%%SpecCode9E`, come il manuale): ogni codice letto va a capo al termine; eventuali CR/LF interni al
   codice vengono rimossi, quindi nessun a capo intermedio.

La **forma esatta** risultante (es. `jABC-123\r\n`) è quella mostrata nell'app e nell'exe, con escape
visibile (`\r`, `\n`, `\t`, `\b`, `\f`, `\xNN`) e in esadecimale.

### 4.2.1 Codici 2D: QR e Data Matrix (UDI dei dispositivi medici)

Oltre ai barcode lineari l'app legge i codici 2D con ZXing:

- **QR Code** (anche **GS1 QR**, con separatori GS): abilitato di default (`66C781`).
- **Data Matrix** (anche **GS1 Data Matrix / UDI**, es. confezioni di dispositivi medici come
  HeartStart Smart Pads o B.Braun): **abilitato di default nell'emulatore**. Nel manuale l'asterisco è
  su Off (`66B790`): si è scelto di attivarlo all'avvio per leggere subito i codici UDI; si disattiva
  con `66B790`, si riattiva con `66B791`; il default di fabbrica (`%%SpecCode93`) lo lascia attivo.
  Agli aggiornamenti da versioni precedenti il Data Matrix viene **riattivato una volta** (migrazione
  delle impostazioni salvate, dove poteva essere rimasto Off); da lì in poi vale l'eventuale `66B790`.
- Entrambi i simboli 2D vengono decodificati anche se il frame è ruotato (il lettore 2D è orientabile);
  i formati lenti (PDF417, MaxiCode, GS1 DataBar, Aztec) sono tentati ogni 3 frame. Per il **Data Matrix
  inclinato** (ZXing da solo fatica oltre ~10°), se non viene rilevato, ogni 3 frame la luminanza viene
  raddrizzata di ±10°/±14°/±20°/±28° e si riprova la sola lettura Data Matrix.
- Il codice viene trasmesso **com'è letto, nell'ordine originale**, senza normalizzazioni né riordino:
  si applicano solo i settaggi ammessi dal manuale (vedi §4.2.4). Il GS iniziale che ZXing restituisce
  per il marcatore FNC1 dei codici GS1 **non** fa parte dei dati e viene tolto subito; con
  **Sostituzione GS Off** (default, come il manuale) viene rimosso anche il carattere GS (`0x1D`)
  interno, mentre con `%%SpecCodeEF` (GS On) resta nel flusso. Con `Codice ID On` il codice è
  preceduto dall'ID della simbologia (`s` per QR, `w` per Data Matrix).
- Copertura ZXing: QR, Data Matrix, Aztec, PDF417, MaxiCode (quest'ultimo configurable ma non
  decodificabile da ZXing Android); Micro QR, Micro PDF417, Han Xin non sono supportati da ZXing.

### 4.2.2 Sezione Scanner avanzato (SensitiveScanner)

Sezione separata dallo scanner di sistema del mirino, per i codici che il decoder standard non riesce a
leggere (stampa blu, moduli piccoli, inclinazione, riflessi, luce non uniforme). Fotocamera posteriore
fino a 1280 px (4:3 preferito), zoom 1,5×, fuoco continuo, torcia comandabile dal pulsante in alto a destra (ON/OFF, spenta all'avvio). Ogni frame
fa la lettura rapida e poi una strategia pesante a rotazione: ROI centrale 72% ingrandita fino a 2×
(bilineare), contrasto + soglia adattiva locale, raddrizzamento del ROI (±8°/±16°/±24°, due angoli per
passata), normalizzazione del contrasto su tutto il frame, PURE_BARCODE su Data Matrix/QR, formati
estesi, codici invertiti. Il risultato viene mostrato con aggancio verde e restituito a `MainActivity`
per l'elaborazione unica dell'emulatore. File: `SensitiveScanner.java` (motore, testabile su JVM) e
`AdvancedScanActivity.java` (sezione a schermo intero).

### 4.2.3 Interpretazione GS1 / UDI nel dettaglio MEMORIA

Toccando una riga del riquadro **MEMORIA** si apre il dialogo «Dettaglio codice»: in alto il **codice
decodificato** (selezionabile) e sotto **solo** i valori richiesti, ciascuno mostrato solo se presente
nel codice:

| Riga mostrata | Da dove viene |
|---|---|
| **Codice** | GTIN dell'AI `(01)` (o `(02)`) |
| **Data di produzione** | AI `(11)`; se `(11)` manca e il lotto inizia con una data `YYMMDD` seguita da un separatore (es. lotto `260408-0952`), la data viene ricavata da quel prefisso (`08/04/2026`) | Nel dettaglio codice e' anche un campo modificabile (facoltativo) in formato GG/MM/AAAA; il valore manuale viene salvato nel record e inviato al PC come P:AAMMGG nel blocco {L:...|P:...|S:...}.
| **Data di scadenza** | AI `(17)` (use by), es. `281008` → `08/10/2028` | Nel dettaglio codice e' anche un campo modificabile (facoltativo) per i codici senza AI 17 (formato GG/MM/AAAA); il valore manuale viene salvato nel record e inviato al PC come `{S:AAMMGG}`.
| **Lotto** | AI `(10)`; se il prefisso è la data di produzione viene tolto (es. `260408-0952` → lotto `0952`) | Nel dettaglio codice e' anche un campo modificabile (facoltativo) per i codici senza AI 10 (max 40 caratteri); il valore manuale viene salvato nel record e inviato al PC come `{L:lotto}`. Con lotto e scadenza manuali il blocco inviato e' `{L:<lotto>|S:<AAMMGG>}` prima di `**descrizione**`; CRI Magazzino lo interpreta e, se il lotto esiste gia', usa i dati del lotto gia' presenti in archivio.
| **Quantità** (modificabile) | **Sempre presente**, anche per codici non GS1. Codici GS1: AI `(37)` se presente, altrimenti default `1`; premendo **Salva** viene sostituito l'AI 37 esistente oppure aggiunto `37<quantità>` in coda. Codici non GS1 (es. `80725497`): valore libero `1..999` (default `1`) salvato nel record; all'**Invia al PC**/`Carica tutti i codici` il codice viene trasmesso ripetuto per la quantità indicata (es. `10` × `80725497`) così il magazzino somma gli articoli senza doverli scansionare 10 volte. In MEMORIA la quantità compare come numero a sinistra della riga. |
| **Descrizione articolo** | Testo libero (max 200 caratteri) inseribile nel dettaglio codice. Può arrivare anche dal codice letto: il testo fra doppi asterischi `**...**` (es. `0105707480023363...2025**cammello a colori**`) diventa la descrizione dell'articolo; il marcatore viene tolto dal codice memorizzato e in trasmissione al PC la descrizione del prodotto viene accodata fra doppi asterischi al codice (es. 80725497**cammello a colori**), cosi' CRI Magazzino la interpreta. La descrizione è per prodotto (GTIN per GS1, codice letto per gli altri): una nuova descrizione sostituisce la precedente su tutti i record dello stesso prodotto; un codice senza `**...**` lascia quella esistente (es. `cammello a colori` → `corallo` → codice senza descrizione resta `corallo`). Compare sotto il codice nella riga di MEMORIA. Per ora resta nell'app. |

- Le date GS1 `YYMMDD` sono mostrate come `GG/MM/AAAA` (anno 20YY; giorno `00` = ultimo giorno del
  mese). Se il codice non contiene nessuno di questi quattro valori il dialogo lo dice.
- Supporta il formato **GS1 concatenato** (con separatore GS `0x1D`, anche iniziale/FNC1, e identificatore
  `]d2`/`]Q3`) e il formato **HRI con parentesi** `(01)…(10)…(17)…`.
- Gli altri AI eventualmente presenti (seriale, paese di origine, prefissi, note sulla cifra di
  controllo, ecc.) vengono riconosciuti internamente da `core/Gs1Parser.java` ma **non** sono mostrati
  nel dettaglio; fa eccezione la **Quantità**, sempre mostrata e modificabile (AI 37 per i codici GS1, valore libero 1..999 per i codici senza AI 37).
- Esempio (codice della foto): `\x1D 01 00884838023703 17 281008 10 260408-0952` →
  **Codice** `00884838023703`, **Data di produzione** `08/04/2026`, **Data di scadenza** `08/10/2028`,
  **Lotto** `0952`.
- Esempio (codice UDI della prima foto): `010800024600685110250241<GS>17300331` →  
  **Codice** `08000246006851`, **Data di scadenza** `31/03/2030`, **Lotto** `250241` (data di produzione
  non presente).

#### Foto prodotto e invio a CRI Magazzino

Nello stesso dialogo **Dettaglio codice** c'è la sezione **Foto prodotto** con il pulsante **Scatta foto**:

- toccando **Scatta foto** si apre la schermata fotocamera **Foto prodotto** (anteprima a schermo intero,
  zoom 1,5×, fuoco continuo, pulsante **Torcia** se supportata) con **Scatta** e **Annulla**: la foto
  diventa un JPEG fino a 1280 px lato massimo, ruotato come l'anteprima;
- dopo lo scatto, al posto del pulsante **Scatta foto** viene mostrata l'**anteprima della foto** (con
  tasto **✕** in alto a destra, `Rimuovi foto prodotto`), anche riaprendo il dettaglio codice o l'app;
  la **✕** cancella la foto dal dispositivo (copia interna, `Pictures/TeraD5100/<codice>.jpg` e
  anteprima) e fa ricomparire **Scatta foto** per rifarla;
- **Cancella memoria** (`%%SpecCode18`) e la rimozione di un singolo record (`✕` in MEMORIA) cancellano
  anche le foto prodotto salvate sul dispositivo (copie interne e `Pictures/TeraD5100`), come per i dati;
- in **modalità Tempo reale** l'app cerca il server di **CRI Magazzino** (`Telefono come lettore (Wi-Fi)`):
  prova l'host del ricevitore sulla porta `48900`, poi la discovery UDP `CRIMAG_LETTORE_DISCOVER_V1`
  sulla porta `48901` e infine le porte `48900`-`48909`; invia `POST /api/tera-photo` con
  `{ code, name, dataUrl, overwrite }`;
- se l'articolo non esiste ancora ma l'app invia `name` (descrizione articolo) e foto, CRI Magazzino risponde 200 con `draft: true` e apre/precompila `Nuovo articolo` (nome, barcode e foto);
- se l'articolo esiste, il PC lo risolve dal codice letto (barcode, codice interno o GS1), salva la foto
  nell'articolo (fonte `TeraD5100`) e come file **`foto_articoli/<codice rilevato>.jpg`** nella
  cartella dati di CRI Magazzino (es. `884838023703.jpg`);
- se l'articolo ha **già una foto**, il server risponde `409 PHOTO_EXISTS` (con codice e descrizione
  articolo): l'app mostra la conferma **Sovrascrivi** / **Annulla** e invia `overwrite: true` solo dopo
  conferma; **Annulla** lascia intatta la foto esistente;
- con **Invia al PC / Carica tutti i codici**: dopo l'ACK dei codici al ricevitore, l'app invia a CRI Magazzino
  le foto dei record in MEMORIA (una per file foto, deduplicate) dallo stesso punto unico PhotoSender usato
  dall'invio singolo; se alcune hanno gia' una foto chiede una sola conferma **Sovrascrivi tutte / Mantieni
  esistenti**; al termine mostra il riepilogo (codici inviati, foto inviate/sostituite, gia' presenti, non
  inviate). Le foto non inviate e quelle inviate restano sul telefono finche' non premi Cancella memoria o la X;
  404/423/offline non cancellano nulla;
- in **modalità Memorizzazione** oppure **offline** (Magazzino non raggiungibile, PC bloccato o rete
  assente) la foto viene salvata in locale sul telefono in **`Pictures/TeraD5100/<codice>.jpg`**
  (nome dal codice rilevato: GTIN GS1 se presente, altrimenti il codice letto), sovrascrivendo il file
  con lo stesso nome; Android 10+ usa la galleria di sistema (nessun permesso extra), versioni
  precedenti la cartella immagini dell'app;
- servono PC con CRI Magazzino aggiornato, sessione sbloccata e server `Telefono come lettore` attivo
  solo per l'invio diretto; senza PC la foto resta comunque salvata sul telefono.

### 4.2.4 Trasmissione: solo impostazioni del manuale (nessuna normalizzazione)

Il codice trasmesso al PC — in tempo reale HID/USB-COM, con «Invia al PC» e «Carica tutti i codici» — è
**quello letto, nell'ordine in cui è nel codice**, senza aggiunte, riordino di AI, parentesi o riformattazione
di date. Si applicano solo i settaggi del manuale, così gli stessi codici a barre di configurazione si
possono usare sulla pistola reale per ottenere lo stesso risultato:

- **Sostituzione GS Off** (`%%SpecCodeEE`, default come manuale): toglie il carattere `0x1D`; il GS
  iniziale (FNC1) non viene mai trasmesso né mostrato;
- **Nessuna rimozione di parentesi**: il Tera D5100 non ha codici di programmazione per eliminare
  caratteri interni (solo prefisso/suffisso, caratteri nascosti ai primi/ultimi posti e sostituzione GS),
  quindi l'app usa gli stessi settaggi del manuale e **non** modifica le parentesi. Le parentesi
  compaiono nel testo solo se sono nel contenuto del codice (es. testo HRI incollato in «Simula
  lettura»); i veri codici GS1 (cifre + separatori GS) non ne contengono e con GS Off escono come cifre;
- **Terminatore LF & CR** (`%%SpecCode9E`, default del manuale e dell'app, una tantum anche per chi
  aggiorna): alla fine di ogni codice letto aggiunge `\r\n` (Invio), così **ogni riga letta va a capo**;
  eventuali CR/LF interni al contenuto vengono rimossi, quindi **nessun a capo intermedio**. Per non avere
  il ritorno a capo finale: `%%SpecCode9F` Nessuno; solo LF: `%%SpecCode9D`; solo CR: `%%SpecCode9C`;
  TAB: `%%SpecCodeA2`;
- **Data Matrix On** (`66B791`), **Codice ID Off** (`A8E7A0`), conversione Off (`%%SpecCodeA5`), nessun
  prefisso/suffisso: tutto come da manuale.

Esempi (testo trasmesso = testo letto, senza GS; in coda LF & CR salvo impostazione diversa):

| Codice letto | Testo trasmesso |
|---|---|
| `\x1D01008848380237031728100810260408-0952` | `01008848380237031728100810260408-0952` |
| `(01)08000246006851 (10)250241 (17)300331` | `(01)08000246006851 (10)250241 (17)300331` |
| `010800024600685110250241<GS>17300331` | `01080002460068511025024117300331` |
| `010404950049779410402004286<GS>112401281729010137352402775023` | `010404950049779410402004286112401281729010137352402775023` |
| `ART-001` | `ART-001` |

Con il terminatore LF & CR ogni codice trasmesso finisce con `\r\n`: nella finestra di testo libero ogni
lettura parte su una nuova riga. Il reset `%%SpecCode93` ripristina LF & CR come nel manuale.

### 4.3 Set di caratteri di escape (Appendice 2, pagg. 56–62)

Per i caratteri di controllo `%%01..%%1F` usati in prefisso/suffisso (e per GS con sostituzione On):

- **Set 0**: NULL, Ctrl+B/C, Custom Key 1–4, Back Space, Tab, Enter, F1–F12, Esc, Alt+028/029…
- **Set 1**: Home, End, frecce, Shift+Tab, Back Space, Tab, Enter, Page Up/Down, F11, F12, F1–F10
- **Set 2**: Ctrl+A…Ctrl+Z, Back Space, Tab, Ctrl+P, …, Ctrl+[, Ctrl+\, Ctrl+], Ctrl+^, Ctrl+_
- **Set 3**: Alt+001…Alt+031
- **Set 4**: Keypad Invio, Cap Lock, frecce, Invio, Tab, delete, Insert, Esc, F11, Home, Stampa schermo,
  Back Space, Shift tab, F12, F1–F10

Nel flusso verso il PC i tasti che producono un byte lo emettono (Enter `\r`, Tab `\t`, Esc `\x1B`,
Back Space `\b`, delete `\x7F`, Ctrl+A..Z = `\x01..\x1A`, Alt+0NN = `\xNN`); i tasti che non producono
un byte (frecce, F1–F12, Home, Stamp, Bloc Maiusc, Custom Key, Shift+Tab, NULL) sono riportati nel
dettaglio ma non aggiungono byte. La tabella completa è in `core/EscapeChart.java`.

### 4.4 Bip e LED (pagg. 02–03)

| Evento | Manuale | Emulatore |
|---|---|---|
| Trasmissione in tempo reale riuscita | segnale acustico + LED verde 1 volta | 1 bip alto + 1 lampeggio verde + vibrazione (se On) |
| Trasmissione non riuscita / fuori portata / nessuna conferma | 3 bip a bassa frequenza + LED verde 3 volte | 3 bip bassi + 3 lampeggi verdi |
| Memorizzazione | breve segnale da basso ad alto + LED verde 1 volta | bip basso→alto + 1 lampeggio |
| Memoria piena | 3 bip a bassa frequenza + LED verde 3 volte | 3 bip bassi + 3 lampeggi, codice non memorizzato |
| Accoppiamento | LED blu lampeggiante finché non avviene; poi fisso | LED blu lampeggiante durante la ricerca/connessione, fisso da collegato |
| Comandi di configurazione | (non specificato) | 2 bip di conferma + 2 lampeggi verdi |

### 4.5 Memoria flash e interrogazioni

- `%%SpecCode11` → modalità memorizzazione: ogni codice letto viene salvato (capacità simulata 4096 record)
  con testo, formato e data/ora; l'anteprima della forma che sarà inviata è mostrata nel riepilogo.
- `%%SpecCode16` Carica tutti i codici: invia al ricevitore tutti i record in ordine (formattati con le
  impostazioni correnti) in un unico batch; dopo l'ack **i record restano in memoria** (l'invio non
  pulisce la memoria: scelta voluta dell'emulatore, così si possono fare più invii); se il ricevitore
  non risponde i record restano in memoria (3 bip bassi). Per svuotare la memoria si usa `%%SpecCode18`
  o la ✕ nel riquadro MEMORIA.
- `%%SpecCode18` Cancella tutti i codici: svuota la memoria senza trasmettere nulla.
- `%%SpecCode17` Record totali → trasmette `Record totali: N` + terminatore.
- `%%SpecCode15` Livello batteria → trasmette `Livello batteria: N%` + terminatore.
- `%%SpecCode39` Versione firmware → trasmette `Tera D5100 Ver.02.1.04` + terminatore.
- `%%SpecCode99` Accoppiamento → LED blu lampeggiante, avvia ricerca/collegamento al ricevitore; LED
  blu fisso e 2 bip quando il ricevitore risponde.

### 4.6 Modalità USB-COM (`%%SpecCodeAE`): emulazione COM virtuale

Il manuale (pag. 04 «Connessione COM virtuale (USB-COM)» e pag. 31–33) prevede che il lettore possa
funzionare **come porta seriale** (con il cavo USB o con il ricevitore 2,4 GHz):

- `%%SpecCodeAE` → **USB-COM (COM virtuale)**: da questo momento il lettore non invia più i codici come
  tastiera HID ma li scrive sulla **porta seriale** (byte grezzi, terminatore compreso, es. `\r\n`).
- `%%SpecCodeA8` → torna a **2.4G Wireless** (tastiera HID). `%%SpecCode93` (default di fabbrica)
  riporta l'interfaccia a 2.4G.

Nell'emulatore:

| Dove | Comportamento in USB-COM |
|---|---|
| App | Ogni lettura invia `"iface":"usb-com"` al ricevitore; la riga di stato mostra `USB-COM (COM virtuale)` e `USB-COM: dati sul COM virtuale del PC`. |
| Ricevitore | **Non usa la tastiera HID**: scrive i byte esatti del codice (codice + terminatore, con GS/TAB/CR/LF intatti) sul **COM virtuale** e risponde con esito `USB-COM -> COM virtuale: N byte inviati (...)`. |
| Display exe | Mostra la forma esatta come sempre (es. `COM-12345\r\n`), HEX ed esito con il dettaglio dei canali raggiunti (`TCP 127.0.0.1:51702 x1`, `pipe x1`, `COMx`). |
| `Carica tutti i codici` | I record della memoria flash vengono scritti in sequenza sul COM virtuale (batch); dopo l'ack i codici restano in memoria. |

**Stabilità digitazione HID**: il ricevitore invia un solo carattere alla volta con una piccola pausa
(4 ms; 25 ms sull'Invio) e serializza le digitazioni (`hidLock`), così più dispositivi collegati o lotti
di più codici non si intrecciano; l'app attende l'ack in modo proporzionale alla lunghezza del batch.

**Canali del COM virtuale** (il programma di destinazione li apre come una porta seriale):

1. **Endpoint seriale TCP** `127.0.0.1:51702` (solo loopback; `--com-tcp N`, `0` per disattivare):
   stream di byte grezzi per terminali/programmi con modalità "serial over TCP".
2. **Named pipe** `\\.\pipe\TeraD5100-COM` (`--pipe NOME`, vuoto per disattivare): lettura con
   `NamedPipeClientStream` (.NET) o `net.connect('\\\\.\\pipe\\TeraD5100-COM')` (Node).
3. **Porta COM reale** (opzionale) `--com COMx [--baud 9600]`: scrive sulla porta indicata, 8N1, senza
   handshake — pensata per un capo di una coppia virtuale (es. **com0com** `COM20↔COM21`: si avvia il
   ricevitore con `--com COM20` e il programma di destinazione apre `COM21`). Senza driver virtuale
   Windows non crea un dispositivo `COMx:`; i canali 1 e 2 sono il COM virtuale senza driver.

**Prova reale eseguita** (tablet + exe in `--no-hid`, logger collegato a `TCP 127.0.0.1:51702`):
`%%SpecCodeAE` → `COM-12345` → il logger riceve `43 4F 4D 2D 31 32 33 34 35 0D 0A` (`COM-12345\r\n`);
`%%SpecCode11` + `MEM-COM-A` + `%%SpecCode16` → il logger riceve `MEM-COM-A\r\n` e la memoria non viene svuotata;
`%%SpecCodeA8` + `WIRELESS-1` → nessun byte sul COM (il codice torna sul canale 2.4G).

### 4.7 Tastiera HID in tempo reale: mai nel programma del ricevitore

In modalità 2.4G/tempo reale la digitazione HID (`SendInput`) va nella **finestra attiva** dove la
tastiera può scrivere (qualsiasi programma: editor, browser, gestionale, …). Il ricevitore tiene
traccia dell'ultima finestra attiva **esterna** (thread di monitoraggio, 100 ms):

- se la finestra in primo piano è un programma esterno → il codice viene digitato lì (comportamento normale);
- se la finestra in primo piano è **quella del ricevitore** (il programma che emula la chiavetta di
  connessione) → il ricevitore **non scrive mai nella propria finestra**: riporta in primo piano
  l'ultima finestra esterna attiva (`AttachThreadInput` + `SetForegroundWindow`) e digita il codice lì;
- se non esiste alcuna finestra esterna valida → il codice non viene digitato e l'esito lo indica
  (`nessuna finestra esterna attiva dove digitare`).

L'esito riporta `reindirizzato dall'ultima finestra attiva (la finestra del ricevitore non viene mai
scritta)`. Se `SendInput` viene bloccato (es. finestra con privilegi superiori/UAC) l'esito lo segnala
e la trasmissione risulta non digitata. Prova eseguita: clic sulla finestra di destinazione (TextBox di
test), clic sulla finestra del ricevitore (in primo piano) e invio di `HID-REDIRECT-1\r\n` → il testo
è comparso nel TextBox di destinazione, non nel ricevitore.

---

## 5. Protocollo app ↔ ricevitore

TCP porta **51700** (configurabile con `--port`), messaggi **JSON di una riga** (UTF-8, `\n`).
Discovery UDP porta **51701** (porta TCP + 1): l'app invia `TERAD5100_DISCOVER`, il ricevitore risponde
`{"app":"TeraD5100-Ricevitore","port":51700,"host":"NOMEPC","version":"1.0.0"}`.

| Direzione | Messaggio |
|---|---|
| App → exe | `{"v":1,"type":"hello","role":"scanner","model":"Tera D5100","fw":"02.1.04","device":"samsung SM-P605"}` |
| exe → app | `{"v":1,"type":"welcome","receiver":"TeraD5100-Ricevitore","host":"NOMEPC","hid":true,"version":"1.0.0","port":51700}` |
| App → exe | `{"v":1,"type":"scan","id":"tx1","format":"CODE_128","raw":"ABC-123","wire":"jABC-123\r\n","wireHex":"6A…","source":"realtime|command","ts":1766920000000,"command":"…","iface":"2.4g|usb-com"}` |
| exe → app | `{"v":1,"type":"ack","id":"tx1","ok":true,"count":1,"typed":true,"outcome":"digitato nella finestra attiva [Blocco note] · 10 tasti"}` (in USB-COM: `typed:false`, `outcome:"USB-COM -> COM virtuale: 12 byte inviati (TCP 127.0.0.1:51702 x1, pipe x1)"`) |
| App → exe | `{"v":1,"type":"batch","id":"tx2","source":"memory","iface":"2.4g|usb-com","items":[{"format":"…","raw":"…","wire":"…","wireHex":"…","ts":0}]}` → ack con `count` |
| App → exe | `{"v":1,"type":"status","mode":"realtime|storage","iface":"2.4g|usb-com","records":0,"battery":100}` (informativo, ogni ~30 s) |
| entrambi | `{"v":1,"type":"ping"}` / `{"v":1,"type":"pong"}` |

- `iface` decide il canale di uscita dell'exe: `usb-com` → byte grezzi sul COM virtuale (nessuna
  digitazione HID); `2.4g` (o assente) → tastiera HID (con reindirizzamento all'ultima finestra esterna
  se quella del ricevitore è in primo piano), oppure solo display se HID è disattivato.

- `wire` contiene i caratteri reali (JSON li codifica con `\r`, `\n`, `\u001d`, …); `wireHex` è la copia
  esadecimale UTF-8 per il display. L'app considera riuscita la trasmissione solo se riceve `ack` con
  `ok:true` entro 2,6 s; altrimenti 3 bip bassi + LED verde 3 volte (e in tempo reale il codice non
  viene memorizzato, come sul dispositivo reale).
- **Più dispositivi insieme**: il ricevitore tiene aperte più connessioni contemporaneamente (telefono,
  tablet, emulatori…): nessun client viene più chiuso all'arrivo di un altro; ogni dispositivo riceve i
  propri `ack` e in alto l'exe mostra l'ultimo dispositivo collegato con `+N dispositivi`.
- **Digitazione HID dell'exe** (`SendInput`): caratteri Unicode con `KEYEVENTF_UNICODE`; `\r`/`\n` →
  Invio (`\r\n` = un solo Invio), `\t` → Tab, `\x1B` → Esc, `\b` → Backspace, `\x7F` → Canc,
  `\x01..\x1A` → Ctrl+A..Z; gli altri controlli sono mostrati ma non digitabili (indicati nell'esito).
  Il testo viene digitato nella finestra attiva esterna; se in primo piano c'è la finestra del
  ricevitore, l'exe la sostituisce con l'ultima finestra esterna attiva (sezione 4.7) e non scrive mai
  dentro di sé. L'esito di `SendInput` viene verificato (tasti bloccati segnalati).

---

## 6. Struttura del progetto

```
TeraD5100/
├─ dist/
│  ├─ TeraD5100.apk                 app Android firmata (debug key locale)
│  └─ TeraD5100-Ricevitore.exe      ricevitore Windows (x86/x64, .NET Framework 4.x)
├─ commands/tera-d5100-commands.json   catalogo 217 comandi (sorgente unico)
├─ tools/
│  ├─ gen_catalog.py                genera CommandCatalog.java dal JSON
│  └─ extract_manual_codes.py       estrazione dei codici dal PDF del manuale (pymupdf + zxing-cpp)
├─ android/
│  ├─ AndroidManifest.xml, build-apk.mjs, libs/core-3.5.3.jar, res/, tools/
│  └─ src/it/terad5100/
│     ├─ core/  TeraEngine.java, Settings.java, Gs1Parser.java (GS1/UDI), EscapeChart.java, MiniJson.java, CommandCatalog.java (generato)
│     ├─ MainActivity.java   riepilogo, collegamento, dialoghi (connessione, impostazioni, memoria, cronologia)
│     ├─ BarcodeDecoder.java   ZXing con le simbologie abilitate (usato dal mirino di MainActivity)
│     ├─ SensitiveScanner.java  motore multi-strategia della sezione Scanner avanzato
│     ├─ AdvancedScanActivity.java  sezione a schermo intero "Scanner avanzato" (1280 px, ROI, torcia)
│     ├─ LinkClient.java     TCP/UDP verso il ricevitore (thread di trasmissione dedicato)
│     ├─ Feedback.java       bip e vibrazione      LedView.java / TriggerButton.java / Ui.java
│     ├─ FullScreen.java     schermo intero immersive (nasconde barra di stato e di navigazione)
├─ windows/
│  ├─ TeraD5100Receiver.cs  WinForms C# 5 (nessuna dipendenza): server TCP/UDP, display, storico, HID
│  │                        (con reindirizzamento all'ultima finestra esterna), ComSink (COM virtuale:
│  │                        TCP loopback, named pipe, porta COM reale)
│  ├─ build-exe.ps1, app.manifest, app.ico
├─ tests/
│  ├─ EngineTest.java       test JVM del motore (297 asserzioni)
│  ├─ Gs1ParserTest.java    test JVM interpretazione GS1/UDI (44 controlli)
│  ├─ PhotoClientTest.java  test JVM client HTTP foto TeraD5100 -> CRI Magazzino (7 controlli)
│  ├─ DecoderTest.java      test JVM BarcodeDecoder + SensitiveScanner + ZXing (30 controlli)
│  ├─ receiver-test.mjs     test di integrazione del ricevitore (UDP, handshake, scan, batch, ping, COM virtuale)
│  └─ run-tests.mjs         esegue tutto (motore + GS1/UDI + client foto Magazzino + decoder + ricevitore)
└─ README.md
```

### Compilare da sorgente
Requisiti: JDK 17+ (`javac`, `jar`, `keytool`), Android SDK (`platforms;android-35`, `build-tools;35.0.0`),
Python 3 con Pillow, Node 20+, `csc.exe` di .NET Framework 4.x (presente in Windows).

```powershell
# dalla cartella del progetto (L:\Progetti\TeraD5100)
# APK (rigenera anche il catalogo e le icone)
node android\build-apk.mjs
# EXE ricevitore
powershell -ExecutionPolicy Bypass -File windows\build-exe.ps1
# Test (motore su JVM + integrazione ricevitore, il ricevitore parte con --no-hid)
node tests\run-tests.mjs
# Pagina di download dell'APK per il telefono (stessa rete Wi-Fi): http://<IP-del-PC>:8080/
node tools\serve-apk.mjs --port 8080
```

---

## 7. Test eseguiti

- `tests/EngineTest.java`: **297 asserzioni** sul motore (catalogo, default di fabbrica, tempo reale,
  memorizzazione, Carica tutti i codici **senza svuotare la memoria**, Cancella/Record totali, rimozione
  di un singolo record (✕), prefisso/suffisso
  con conferma/annullamento/timeout, caratteri nascosti, conversioni, terminatori, Codice ID, GS,
  EAN/UPC con tutte le opzioni, filtri simbologie, set di escape, timestamp, batteria, interfaccia
  2.4G/USB-COM, persistenza JSON).
- `tests/Gs1ParserTest.java` (Gs1Parser, JVM): **44 controlli** — UDI della foto (prodotto, lotto,
  scadenza), **codice farmaceutico della foto** `01 00884838023703 17 281008 10 260408-0952` (GTIN,
  scadenza 08/10/2028, data di produzione 08/04/2026 ricavata dal prefisso del lotto, lotto 0952, anche
  senza GS iniziale e con AI 11 esplicito), lotto con prefisso non-data lasciato invariato, formato con
  parentesi, QR GS1 con GS, giorno 00 = fine mese (28/02/2029), data non valida, cifra di controllo GTIN
  errata, AI produzione/seriale/quantità/paese di origine, GS tra campi variabili, codici non GS1
  (`ART-001`, URL), identificatore `]d2`, **quantità AI 37**: lettura (35), sostituzione (35→2),
  aggiunta in coda a HRI `(37)1`, dopo campo fisso (`374`) e dopo campo variabile (`GS+371`), codice
  non GS1 invariato.
- `tests/PhotoClientTest.java` (MagazzinoClient, JVM con finto server HTTP): **7 controlli** — ping del
  server `cri-magazzino`, invio foto (`code`, `name`, `dataUrl`, `overwrite`), risposta `409 PHOTO_EXISTS` con
  dati articolo per la conferma, sovrascrittura con `overwrite: true`, parsing di `fileName`.
- `tests/DecoderTest.java` (BarcodeDecoder + SensitiveScanner + ZXing, JVM): **30 controlli** con codici
  2D generati al volo — Data Matrix GS1 (diritto e con frame ruotato), Data Matrix con separatore GS,
  Data Matrix disabilitato (ignorato), QR GS1 (diritto e ruotato), punti `ResultPoint` per il riquadro di
  aggancio (anche con frame ruotato), Data Matrix UDI della foto (blu su bianco) e inclinato di
  ±15°/24° con raddrizzamento automatico, uscita del motore (wire con terminatore, GS rimosso/mantenuto),
  **Scanner avanzato**: Data Matrix UDI blu piccolo (22% della larghezza) inclinato 18° con poco
  contrasto e luce non uniforme, QR piccolo inclinato 14°, frame ruotato `rotateDir=1`.
- `tests/receiver-test.mjs` (porta 54320, `--no-hid`, COM TCP 54322, pipe di test): **22 controlli** —
  discovery UDP, handshake TCP, **due dispositivi collegati insieme** (il primo resta collegato e
  risponde), `scan`+`ack` (2.4G), caratteri di controllo, `batch`, `ping`, `status`, e **modalità
  USB-COM**: scan → byte esatti sul COM TCP e sul named pipe, GS/TAB/LF intatti (`41 1D 42 09 0A`),
  2.4G che non tocca il COM, batch di 2 record in sequenza sul COM.
- **Interfaccia su emulatore Android 15 (API 35)**: schermata principale con mirino (anteprima
  fotocamera, scena virtuale), GRILLETTO compatto sotto il mirino, link e voce di menu **Scanner
  avanzato**, MEMORIA con l'ultimo codice in cima (ART-002 sopra ART-001; rimozione ✕), CRONOLOGIA
  dalla lettura più recente, scansioni di prova (`%%SpecCode11`, ART-001, ART-002, `%%SpecCode93`,
  `%%SpecCode18`, pulizia cronologia) e collegamento al ricevitore del PC (`10.0.2.2:51700`).
  **Scanner avanzato** verificato a schermo intero sull'emulatore: anteprima 1280×960, zona sensibile
  azzurra, strategie a rotazione nei log (`zona sensibile ingrandita 1,5×`, `contrasto + soglia
  adattiva`, `raddrizzamento -8°`, ~180–390 ms/frame), ✕ che torna al mirino riaprendo la fotocamera e
  prova end-to-end del ritorno del codice (ART-ADV-001 letto nella sezione e salvato in MEMORIA in cima).
- **Pulsanti ai lati del GRILLETTO su emulatore**: «Invia al PC» → cronologia «TRASMESSO AL PC ·
  %%SpecCode16 · [1/2] UPLOAD-1, [2/2] UPLOAD-2» con MEMORIA ancora 2 / 4096; «Cancella memoria» →
  MEMORIA 0 / 4096 «Nessun codice in memoria.» e cronologia «COMANDO DI CONFIGURAZIONE · %%SpecCode18».
- **Dettaglio codice in MEMORIA e chip modalità su emulatore**: toccando la riga del codice UDI
  `01080002460068511730033110250241` si apre «Dettaglio codice» con GTIN 08000246006851 (cifra di
  controllo OK), Scadenza 31/03/2030 e Lotto 250241 (screenshot `app-dettaglio-gs1.png`). Il chip
  «Modalità: Memorizzazione ⇄» / «Modalità: Tempo reale ⇄» cambia modalità al tocco (sottotitolo del
  GRILLETTO aggiornato: «Memorizza in memoria» ↔ «Tocca per leggere», voce in cronologia).
- **Schermo intero su emulatore Android 15**: schermata principale e Scanner avanzato senza barra di
  stato in alto né barra di navigazione in basso; dopo la chiusura dello Scanner avanzato la
  schermata principale torna a tutto schermo.
- **Prova reale su tablet samsung SM-P605 (Android 7.1.2) + ricevitore sul PC (Windows)**:
  - scoperta automatica in rete (UDP broadcast) e collegamento al ricevitore;
  - comandi di configurazione (`%%SpecCode11` memorizzazione, `%%SpecCode10` tempo reale,
    `%%SpecCode9B` + `%%09` + `%%SpecCode9B` suffisso TAB, `A8E7A1` Codice ID, `%%SpecCode93` default);
  - memorizzazione di 2 codici, `%%SpecCode17` → `Record totali: 2\r\n` sul display del ricevitore,
    `%%SpecCode16` → batch dei 2 record, memoria NON svuotata dopo l'ack (i 2 record restano);
  - codice dato in tempo reale con suffisso: `ABC-123\t\r\n` mostrato identico su app ed exe;
  - `GRILLETTO` → apertura fotocamera, permesso, mirino, torcia ON/OFF, `Annulla` → ritorno al riepilogo;
  - digitazione HID: inviato `HID-TEST-123\r\n`, il ricevitore riporta `digitato nella finestra attiva … 13 tasti`.
  - **USB-COM / COM virtuale** (exe con `--no-hid`, logger collegato a `TCP 127.0.0.1:51702`):
    `%%SpecCodeAE` → `COM-12345` → il logger riceve `COM-12345\r\n` (hex `434F4D2D31323334350D0A`);
    `%%SpecCode11` + `MEM-COM-A` + `%%SpecCode16` → il logger riceve `MEM-COM-A\r\n` e la memoria non
    si svuota; `%%SpecCode10` + `%%SpecCodeA8` + `WIRELESS-1` → nessun byte sul COM (ritorno al canale 2.4G).
  - **HID con ricevitore in primo piano**: clic sulla finestra di destinazione (TextBox di test), clic
    sulla finestra del ricevitore, invio di `HID-REDIRECT-1\r\n` → il testo compare nel TextBox di
    destinazione (`HID-REDIRECT-1<CR><LF>`, 15 tasti) con esito
    `digitato nella finestra attiva [TeraD5100 HID target] · 15 tasti · reindirizzato dall'ultima
    finestra attiva`; la finestra del ricevitore non riceve nulla.
  - **Solo Wi-Fi, senza cavo dati** (adb spostato su TCP/IP: `adb tcpip 5555` → seriale
    `192.168.1.44:5555`, il seriale USB non è più tra i dispositivi adb; il cavo resta solo per la
    ricarica):
    - connessione dell'app al ricevitore su `wlan0`: socket TCP `192.168.1.44 → 192.168.1.39:51700`
      (verificata sul PC con `Get-NetTCPConnection`);
    - USB-COM via Wi-Fi: `%%SpecCodeAE` + `COM-WIFI-1` → il logger COM sul PC riceve `COM-WIFI-1\r\n`
      (hex `434F4D2D574946492D310D0A`); `%%SpecCode11` + `MEM-WIFI-A` + `%%SpecCode16` → `MEM-WIFI-A\r\n`;
      `%%SpecCodeA8` → ritorno al canale 2.4G;
    - HID via Wi-Fi: con una finestra di destinazione in primo piano, la lettura `WIFI-HID-7` inviata
      dal tablet (adb Wi-Fi) arriva digitata nel TextBox (`WIFI-HID-7<CR><LF>`), esito exe
      `digitato nella finestra attiva [TeraD5100 WiFi HID target]`.
    - Se il tablet viene riavviato l'adb torna su USB; per riattivare l'adb Wi-Fi: `adb tcpip 5555`.
      L'app non usa adb: la connessione al ricevitore è sempre e solo di rete.
  - **Lettura di un barcode fisico con la fotocamera**: inquadrato il codice Code 128 stampato
    `%%SpecCode11` («Modalità di memorizzazione») della pagina di configurazione → letto e decodificato
    in 52 ms (fotocamera 960×720 NV21, `info.orientation=0`, `displayOrientation=90` → rotazione
    oraria), comando eseguito e ritorno automatico al riepilogo con «Modalità di memorizzazione».
    Durante la prova è stato corretto un difetto della rotazione frame: sui tablet con sensore a 0 in
    attività portrait il frame NV21 va ruotato secondo `displayOrientation` (90/270), non secondo
    `sensorOrientation` (0); ora il mirino/scanner usa `displayOrientation` e, come ripiego, ruota
    ciclicamente il frame sulle 4 rotazioni. I formati lenti (PDF417, MaxiCode, DataBar, Aztec) sono
    tentati ogni 3 frame, la lettura invertita solo con `VIDREV2` (default: solo regolare).

> Nota porte: su alcuni PC Windows gli intervalli di porte dinamiche riservati da Hyper-V/WSL possono
> includere la 51700/51701 (verifica con `netsh interface ipv4 show excludedportrange protocol=udp`).
> In tal caso avvia il ricevitore con `--port N` (es. `--port 54320`): la ricerca in rete resta sulla
> UDP 51701 (modificabile con `--udp-port`), l'app trova il ricevitore e si collega alla porta N
> contenuta nella risposta; in alternativa inserisci IP e porta N a mano nel dialogo di collegamento.

---

## 8. Note di fedeltà e limiti dichiarati

Dove il manuale non specifica il dettaglio, l'emulatore adotta la convenzione indicata:

- **Formato delle risposte** a `Record totali`, `Livello batteria`, `Mostra versione firmware`: testo
  `Record totali: N`, `Livello batteria: N%`, `Tera D5100 Ver.02.1.04` seguito dal terminatore corrente
  (il manuale dice solo "trasmette al PC …").
- **Capacità memoria flash**: 4096 record (il manuale non indica il valore).
- **Nessuna normalizzazione nel testo trasmesso**: il codice arriva al PC come letto, nell'ordine
  originale, con i soli settaggi del manuale; il GS iniziale (FNC1) non viene mai mostrato né trasmesso e
  la **Sostituzione GS è Off di default** (come il manuale, una tantum anche per chi aggiorna), quindi
  nessun `\x1D` nel flusso né nell'interfaccia. `%%SpecCodeEF` riattiva il GS se necessario.
- **Terminatore LF & CR di default nell'app** (come il manuale, `%%SpecCode9E`; applicato una tantum
  anche per chi aggiorna): ogni codice letto va a capo al termine; eventuali CR/LF dentro il codice vengono
  rimossi, così non ci sono a capo intermedi. Per avere una sola riga senza Invio finale si scansiona
  `%%SpecCode9F` «Terminatore: Nessuno»; solo CR/PF: `%%SpecCode9C`; solo LF: `%%SpecCode9D`; TAB: `%%SpecCodeA2`.
- **Data Matrix attivo di default** nell'emulatore (il manuale ha l'asterisco su Off, `66B790`):
  scelta voluta per leggere subito i codici UDI / GS1 Data Matrix dei dispositivi medici; `66B790`
  lo disattiva e `%%SpecCode93` lo lascia attivo.
- **Invio senza cancellazione**: `Carica tutti i codici` (`%%SpecCode16`) trasmette tutti i record al PC
  ma **non pulisce la memoria** (scelta voluta dell'emulatore, diversa dal comportamento del lettore reale
  descritto nel manuale, per poter reinviare i codici più volte). La memoria si svuota solo con
  `%%SpecCode18` («Cancella tutti i codici») o rimuovendo i singoli record con la ✕ nel riquadro MEMORIA
  (funzione dell'interfaccia dell'emulatore, non un comando del manuale).
- **Più dispositivi collegati insieme**: il ricevitore accetta più client contemporaneamente (telefono,
  tablet, emulatori); in precedenza l'arrivo di un nuovo client chiudeva il precedente e due
  dispositivi attivi si «rubavano» il collegamento a vicenda.
- **Timestamp**: `yyyy-MM-dd HH:mm:ss` (prima o dopo il codice, separato da uno spazio).
- **Escape set predefinito**: Set 0 (il manuale non indica l'asterisco).
- **Layout tastiera, vibrazione, interfaccia, sensibilità, timer sonno, modalità scansione, intervallo,
  Aimer/Luci, specchi, video inverso**: memorizzati, mostrati e applicati dove hanno effetto
  nell'emulatore; il layout non altera i caratteri trasmessi perché l'exe digita Unicode (indipendente
  dal layout) e l'illuminazione/aimer/sensibilità non hanno un equivalente hardware nel telefono.
- **Opzioni Codabar/Code 39/Code 11/Telepen/Addenda**: memorizzate e mostrate; l'eventuale influenza sui
  dati trasmessi è limitata a quanto ZXing restituisce (es. Codabar senza start/stop, Code 39 già in
  ASCII completo quando presente). Le opzioni EAN/UPC e UPC-E sono applicate integralmente.
- **Errori/duplicati del manuale**:
  - pag. 20, secondo codice (Codice 32 Off): barcode non leggibile nel PDF → `6687B0` (per simmetria con
    `6687B1` On e come già riportato in `mobile/.../TeraManualCodes.java`).
  - pag. 33, terzo codice (UPC-E convertito a UPC-A On): barcode corrotto nel PDF → `6DB7B1` (coppia di
    `6DB7B0` Off*). L'etichetta "Trasmettere la cifra di controllo" di `6DB791` è interpretata come
    "Trasmetti cifra di sistema" (coppia di `6DB790` "Non trasmettere la cifra di sistema*").
  - pag. 40, primo codice (Nascondi i primi caratteri): illeggibile → `%%SpecCodeA0` (coppia di
    `%%SpecCodeA1` "Nascondi gli ultimi caratteri"). Pag. 43, "15 cifre": illeggibile → `%%0F`
    (sequenza `%%01..%%10`).
  - `9EF881` (Codabar "Valida, ma non trasmetti") è dedotto dalla famiglia `9EF880/82` (non presente
    come barcode nel manuale).
  - `66A791/A0` è usato dal manuale sia per GS1 DataBar Omnidirezionale (pag. 24) sia per RSS-14
    (pag. 29): stesso comando. `6DF781/80` sono le opzioni EAN-13 (trasmetti/non trasmettere cifra di
    controllo), non DataBar.
- **Capacità dello scanner Android**: i formati che ZXing non decodifica (Micro QR, Micro PDF417, Han Xin,
  MaxiCode, Matrix 2 of 5, Telepen, Pharmacode, Airline, Straight 2 of 5, Hong Kong 2 of 5, Code 32,
  Composite) restano configurabili ma non sono leggibili dalla fotocamera; il filtro simbologie li
  esclude comunque.
- **"USB virtuale"**: il collegamento telefono↔exe è di rete (Wi-Fi o tethering USB); il ricevitore
  presenta i codici al PC come tastiera HID tramite `SendInput` (modalità 2.4G, con reindirizzamento
  all'ultima finestra esterna se è in primo piano la finestra del ricevitore) oppure come stream di byte
  grezzi sul COM virtuale (modalità USB-COM, `%%SpecCodeAE`).
- **COM virtuale**: senza un driver kernel (es. com0com) Windows non crea un dispositivo `COMx:`; il COM
  virtuale driverless è esposto come endpoint seriale TCP su `127.0.0.1:51702` e come named pipe
  `\\.\pipe\TeraD5100-COM`. Con una coppia virtuale installata (com0com/VSPD o porte COM reali) l'opzione
  `--com COMx [--baud N]` scrive su una vera porta COM (8N1, senza handshake). La velocità/parametri
  della porta non sono configurabili dai codici del manuale (il manuale non prevede codici di baud rate);
  `--com`/`--baud` sono opzioni del ricevitore.
- **Tastiera HID e finestra del ricevitore**: il ricevitore non digita mai nella propria finestra; se è
  in primo piano reindirizza all'ultima finestra esterna attiva (sezione 4.7). Il rilevamento usa un
  campionamento ogni 100 ms della finestra in primo piano: una finestra esterna attivata e chiusa in
  meno di ~100 ms prima di una lettura potrebbe non essere ricordata (in tal caso l'esito segnala
  «nessuna finestra esterna attiva dove digitare»).
