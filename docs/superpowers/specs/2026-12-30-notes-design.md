# Notes: Design

**Wofür:** Mitschriften in der Schule auf dem Samsung-Tablet (Galaxy Tab S7 FE mit S Pen), dieselben Hefte auf dem Handy, verbunden mit Upcurve und Planer. Ersetzt die alte Notizen-App, deren Oberfläche überladen war.

## Ziele
- Aufschlagen und schreiben: Ein Heft ist mit einem Tipp offen, Werkzeuge stehen in einer Zeile, Einstellungen nur zum gewählten Werkzeug in der zweiten.
- Stiftverhalten der alten App (Druckkurve, Breiten, Radieren mit der Stifttaste, Formen durch Stillhalten).
- Funktionen von GoodNotes: Papierarten, PDF beschriften, Lasso, Formen, Text, Bilder, Scan, Suche in Handschrift und PDF, Aufnahme mit Mitlauf, Karteikarten, zwei Hefte nebeneinander, Lesezeichen, Präsentation mit Laserpointer, Export.
- Alte Hefte und eigene PDFs lassen sich übernehmen.

**Nicht dabei:** gemeinsames Schreiben in Echtzeit, Vorlagen-Laden, KI auf Servern. Aus der alten App entfallen Mindmap, Vokabeltrainer und die Schrift aus der eigenen Handschrift.

## Gewählter Weg
| Weg | Urteil |
|---|---|
| **Kotlin mit eigener Zeichenfläche** (gewählt) | geringste Verzögerung, voller Zugriff auf Druck und Stifttaste |
| Web-App in Hülle wie der Planer | gleiche Technik, aber Stift spürbar träger |
| Alte App umbauen | Oberfläche und Daten zu eng verwoben |

## Aufbau
- `core/` Seiten, Striche, Dateiformat, Rechnen. `ink/` Zeichenfläche. `data/` Speichern, Abgleich, Untis, Planer, PDF, Ton. `ui/` Oberfläche.
- Farben und Schriften wie im Planer. Auffallen sollen nur die Heftumschläge in der Fachfarbe, alles andere bleibt ruhig.
- **Abgleich:** eigene Dokumente `c_notes_*` im Upcurve-Konto. Der neuere Stand gewinnt; wurde dieselbe Seite auf zwei Geräten geändert, bleiben beide Fassungen („Zweite Fassung“). Aufnahmen und Dateien über 60 MB bleiben auf dem Gerät.
- **Fremde Daten:** Aus Upcurve und Planer wird nur gelesen. Geschrieben werden einzig einzelne Hausaufgaben des Planers. `guard()` in `data/Cloud.kt` verhindert alles andere.
