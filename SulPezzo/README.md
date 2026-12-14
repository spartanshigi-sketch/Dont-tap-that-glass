# Sul Pezzo

Una lista di cose da fare che resta sullo schermo, sopra tutte le app, finché non la svuoti.

## Cosa fa
- **L'app:** tema scuro con l'accento giallo della lista, quattro schede in basso (Lista, Focus, Reminder, Impostazioni). Le impostazioni sono divise in pagine (Aspetto, Movimento, Ore libere, App che distraggono, App escluse, Permessi). Pausa e "Spegni" sono in alto nella Lista.
- Le voci aggiunte compaiono in sovrimpressione: di base testo giallo puro con contorno nero. Il testo non si può chiudere.
- Una voce sparisce solo quando la segni come fatta nell'app (con conferma: "L'hai fatta davvero?").
- **Aspetto:** 9 posizioni (griglia 3×3), 5 distanze dal bordo, testo da 14 a 72 sp, quante voci mostrare (da 1 a tutte; le altre diventano "+ altre N"), colore del testo (tavolozza o #RRGGBB), 9 font, contorno acceso/spento con colore e spessore. C'è un'anteprima in scala.
- **Primo passo:** quando una voce è in lista da 3 giorni, l'app chiede "qual è il primo passo da 5 minuti?" e lo mette in cima. "Non ora" rimanda la domanda di 2 giorni. Quando segni fatto un passo, ti chiede il prossimo (oppure se la voce grande è finita). Si può chiedere anche a mano, tenendo premuta una voce.
- **Focus:** una sessione di 15, 25, 50 o 90 minuti su una voce (o su niente in particolare). Sullo schermo c'è solo quella voce con il conto alla rovescia, anche nelle ore libere, in pausa o a lista spenta. Le app che distraggono sono bloccate (super aggressiva oppure lista grande, a scelta), senza tolleranza né "Sei sicuro?"; le app escluse restano libere e i reminder compaiono lo stesso. Alla fine arriva una notifica e l'app ti chiede se hai finito la voce.
- **Voci che invecchiano:** in fondo a ogni voce c'è da quanti giorni è in lista, es. "(3 gg)". Se vuoi, ogni giorno la voce diventa un po' più grande e più rossa (al massimo dopo una settimana).
- **Oggi:** nell'app c'è sempre il bilancio della giornata: cose fatte, tempo perso nelle app che distraggono (con le tre peggiori), quante volte hai rinunciato ad aprirle e i minuti guadagnati. Il tempo perso può comparire anche sullo schermo, in fondo alla lista (si spegne con un interruttore).
- **Movimento:** ferma, rimbalza per lo schermo come il logo DVD (volendo cambia colore a ogni rimbalzo), appare e scompare in dissolvenza, oppure riappare ogni volta in un punto diverso. Tenendo premuto il testo in movimento si ferma e resta visibile; riparte 4 secondi dopo averlo lasciato.
- **Ore libere:** quante fasce vuoi (es. 12:00–15:00, 20:30–07:00): in quei momenti la lista sparisce e la modalità aggressiva è spenta.
- **App escluse:** lì la lista non compare mai (es. banca, mappe). Sul Pezzo stessa è esclusa di base: mentre sei nell'app la lista non si vede.
- **Reminder:** a una data e ora precise, ogni giorno o in alcuni giorni della settimana. Quando arriva compare in cima alla lista con il colore complementare, oppure per qualche minuto da solo al posto della lista. Resta finché non lo segni fatto, non finisce mai in "+ altre N" e compare anche nelle ore libere, in pausa o a lista spenta. Arriva anche una notifica.
- **Modalità aggressiva:** scatta quando apri un'app che ti distrae (Instagram, TikTok, YouTube…). Tre tipi:
  - **Standard:** la lista diventa grande e si sposta al centro.
  - **Sei sicuro?:** prima di entrare, una schermata ti chiede se vuoi davvero (i video sotto si fermano). "No, torno al lavoro" ti riporta alla Home; "Sì, entro" si sblocca dopo 5 secondi e poi l'app si usa normalmente. Il sì vale finché non stai fuori da quell'app per più di 20 secondi o non spegni lo schermo. Se hai messo un limite di tempo, quando finisce scatta comunque la modalità standard.
  - **Super aggressiva:** lo schermo si riempie di cartelli di pericolo, nastro giallo-nero, lampeggianti ed emoji che rimbalzano, e l'app sotto non si può toccare. Con la suoneria attiva parte anche una sirena (e la vibrazione). Si esce tornando alla Home. Le luci pulsano lentamente (meno di 3 volte al secondo).
  - **Tolleranza / limite di tempo:** puoi concederti qualche minuto (1, 2 o 5 minuti ogni ora, oppure 10, 20 o 30 al giorno). I minuti si sommano tra tutte le app che distraggono; mentre li usi c'è un conto alla rovescia sullo schermo.
  - **Minuti guadagnati:** ogni voce fatta aggiunge 2, 5, 10 o 15 minuti alla tolleranza di oggi (si usano dopo quella normale). Valgono solo le voci rimaste in lista almeno 15 minuti; a mezzanotte si azzerano.
- **Pausa:** 30 minuti, massimo 3 al giorno.
- **Spegnere la lista:** devi scegliere quando vuoi il promemoria per riaccenderla. Se non scegli un orario, il promemoria arriva ogni 4 ore, mai tra mezzanotte e le 7.
- Riparte da sola dopo il riavvio del telefono.

## Come compilare l'APK

### Opzione A: GitHub (senza installare nulla)
1. Nel repository questa cartella sta in `SulPezzo/`, e il workflow in `.github/workflows/` nella radice del repository (lavora con `working-directory: SulPezzo`).
2. Carica le modifiche: la compilazione parte da sola su **Actions** e dura circa 3–4 minuti.
3. Apri l'esecuzione completata e scarica **SulPezzo-apk** (uno zip con dentro l'APK).

### Opzione B: Android Studio
1. File › Open › seleziona questa cartella.
2. Build › Build App Bundle(s) / APK(s) › Build APK(s).
3. Trovi l'APK in `app/build/outputs/apk/`.

L'APK è firmato sempre con la stessa chiave (`app/sulpezzo.keystore`), quindi si installa sopra la versione precedente senza perdere la lista e le impostazioni.

## Primo avvio sul telefono
1. Installa l'APK. Android chiederà di consentire l'installazione da origini sconosciute.
2. Apri l'app e concedi i permessi dalle schede gialle:
   - **Mostra sopra le altre app:** indispensabile.
   - **Notifiche:** servono per i reminder e per i promemoria.
   - **Accesso ai dati di utilizzo:** serve per la modalità aggressiva, le app escluse e il tempo perso.
   - **Sveglie e promemoria:** solo se compare, per avere i reminder puntuali al minuto.
   - **Batteria:** escludi l'app dall'ottimizzazione, così il telefono non la chiude.
3. Su Android 13 e successivi, se il permesso "accesso ai dati di utilizzo" è grigio: vai in Impostazioni › App › Sul Pezzo, apri il menu ⋮ in alto a destra e tocca **Consenti impostazioni con restrizioni**.

## Note
- Con il movimento attivo e "tieni premuto per fermarlo", i tocchi proprio sopra il testo vanno al testo e non all'app sotto. Fuori dal testo tutto funziona normalmente.
- Il rimbalzo consuma un po' più batteria della lista ferma (si ferma da solo a schermo spento).
- L'app usa il permesso `USE_EXACT_ALARM` per i reminder puntuali: va bene per un'app installata a mano, ma sul Play Store è riservato a sveglie e calendari.

## Personalizzare
- **Fascia senza promemoria e intervallo di 4 ore:** `ReminderTimes.java`
- **App che distraggono preselezionate, opzioni di tolleranza, durata e numero delle pause:** `Store.java`
- **Colori, font e spessori del contorno:** `Looks.java`
- **Cartelli, scritte e intensità della modalità super aggressiva:** `ChaosView.java`
- **Schermata "Sei sicuro?" e secondi di attesa:** `AskView.java`
- **Durate del focus, dopo quanti giorni chiedere il primo passo:** `Store.java`
- **Colori dell'interfaccia:** `Ui.java` (e `res/values/colors.xml`)
- **Minuti guadagnati e tempo minimo in lista:** `Store.java`
- **Suono della sirena:** `Siren.java`
