# Sul Pezzo

Una lista di cose da fare che resta sullo schermo, sopra tutte le app, finché non la svuoti.

## Cosa fa
- Le voci aggiunte compaiono in sovrimpressione: testo giallo con contorno nero leggero. Il testo non si può toccare, spostare o chiudere.
- Una voce sparisce solo quando la segni come fatta nell'app (con conferma: "L'hai fatta davvero?").
- **Aspetto:** puoi scegliere la posizione (7 opzioni), quante voci mostrare (1–5) e la dimensione del testo. C'è un'anteprima.
- **Modalità aggressiva:** quando apri un'app che ti distrae (Instagram, TikTok, YouTube…), la lista diventa grande e si sposta al centro. Le app si scelgono dall'elenco.
- **Pausa:** 30 minuti, massimo 3 al giorno.
- **Spegnere la lista:** devi scegliere quando vuoi il promemoria per riaccenderla. Se non scegli un orario, il promemoria arriva ogni 4 ore, mai tra mezzanotte e le 7. Anche dopo un promemoria scelto da te, se la lista è ancora spenta, si passa a ogni 4 ore.
- Riparte da sola dopo il riavvio del telefono.

## Come compilare l'APK

### Opzione A: GitHub (senza installare nulla)
1. Crea un repository su GitHub e carica il contenuto di questa cartella.
2. Vai su **Actions**: la compilazione parte da sola e dura circa 3–4 minuti.
3. Apri l'esecuzione completata e scarica **SulPezzo-apk** (uno zip con dentro l'APK).

### Opzione B: Android Studio
1. File › Open › seleziona questa cartella.
2. Build › Build App Bundle(s) / APK(s) › Build APK(s).
3. Trovi l'APK in `app/build/outputs/apk/`.

## Primo avvio sul telefono
1. Installa l'APK. Android chiederà di consentire l'installazione da origini sconosciute.
2. Apri l'app e concedi i permessi dalle schede gialle:
   - **Mostra sopra le altre app:** indispensabile.
   - **Notifiche:** servono per i promemoria.
   - **Accesso ai dati di utilizzo:** serve per la modalità aggressiva.
   - **Batteria:** escludi l'app dall'ottimizzazione, così il telefono non la chiude.
3. Su Android 13 e successivi, se il permesso "accesso ai dati di utilizzo" è grigio: vai in Impostazioni › App › Sul Pezzo, apri il menu ⋮ in alto a destra e tocca **Consenti impostazioni con restrizioni**.

## Personalizzare
- **Fascia senza promemoria e intervallo di 4 ore:** `ReminderTimes.java`
- **App che distraggono preselezionate, durata e numero delle pause:** `Store.java`
- **Colori del testo e spessore del contorno:** `OutlineTextView.java`
