# Notes

Mitschriften für die Schule: schreiben mit dem S Pen, PDFs beschriften, Karteikarten, Noten. Verbunden mit Upcurve und Planer. Für Android 10 und neuer, Tablet und Handy.

## Installieren
APK aus den [Releases](../../releases) laden und öffnen. Auf dem Handy dieselbe APK nehmen und mit demselben Konto anmelden.

## Einrichten
- **Konto:** Einstellungen, Konto, mit E-Mail und Passwort des Upcurve-Kontos anmelden. Für „Mit Google“ muss die App einmal in der Firebase-Konsole eingetragen sein: Paketname `de.toniammersee.notes` und der SHA-1 des Signaturschlüssels (steht im Bauprotokoll unter „Signaturschlüssel einrichten“).
- **Alte Notizen:** in der alten App eine Sicherung (ZIP) erstellen, dann hier in den Einstellungen übernehmen. Zweimal übernehmen schadet nicht.
- **Stundenplan:** in WebUntis im Browser auf das Profil, „Freigaben“, „Zugriff über Untis Mobile“, „Anzeigen“, und den QR-Code in den Einstellungen scannen.

## Bedienung
Oben stehen Hefte, Karten und Noten. Ein Tipp auf „Alle Fächer“ wechselt das Fach und führt zu Favoriten und Papierkorb. Im Heft gibt es eine Werkzeugzeile: Ein Tipp auf die Strichbreite stellt den Stift ein, **Plus** fügt etwas ein, die **drei Punkte** haben Geodreieck, Aufnahmen und das zweite Heft, ein Tipp auf die Seitenzahl zeigt alle Seiten.

Der Stift schreibt, der Finger blättert, zwei Finger zoomen. Die Taste am S Pen radiert. Zwei-Finger-Tipp macht rückgängig, Drei-Finger-Tipp stellt wieder her. Wer am Ende eines Strichs kurz stillhält, bekommt eine saubere Form.

## Bauen
```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```
GitHub Actions baut jede Änderung und probiert sie auf einem Tablet-Emulator aus. Auf `main` entsteht für jede neue Versionsnummer ein Release.

**Signaturschlüssel:** Der Keystore liegt base64-kodiert als Secret `ANDROID_KEYSTORE_BASE64` in den Repository-Einstellungen, nie im Code. Ohne ihn entsteht nur eine Test-APK, über die sich spätere Versionen nicht installieren lassen.

Design: [docs/superpowers/specs/2026-12-30-notes-design.md](docs/superpowers/specs/2026-12-30-notes-design.md). Schriften: siehe `licenses/`.
