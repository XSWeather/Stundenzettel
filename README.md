# Stundenzettel

Arbeitszeiterfassung für **Windows, Ubuntu und macOS** — Stempeluhr, Pausen nach ArbZG, Feiertage, Projektbudgets, signierte Monatsberichte. Java 22, keine Fremdbibliotheken (außer SQLite), Daten lokal und AES-256-verschlüsselt.

![Zeiterfassung](docs/screenshots/02-zeiterfassung.png)

## Starten

```
run.cmd            # Windows (Doppelklick)
./run.sh           # Linux / macOS
run.cmd demo       # mit Beispieldaten: anna@demo.de / Demo-Zugang-2026
```

JDK 22 wird automatisch gesucht (unter Windows bei Bedarf geladen). Mehr: [run.md](run.md) · Installer bauen: `build.cmd` / `./build.sh` · Details: [BUILD.md](BUILD.md)

## So sieht es aus

| | |
|---|---|
| ![Anmeldung](docs/screenshots/01-login.png) **Anmeldung** — „Angemeldet bleiben“ mit IP-Bindung | ![Stempeluhr](docs/screenshots/06-stempeluhr.png) **Stempeluhr** — ein Klick, Pausen werden erkannt |
| ![Projekte](docs/screenshots/03-projekte.png) **Projekte & Budget** — Stunden, Geld, Prognose | ![Team](docs/screenshots/04-team.png) **Team** — wer arbeitet, Salden, Monatsstatus |
| ![Urlaub](docs/screenshots/05-urlaub.png) **Urlaubsanträge** — genehmigen oder ablehnen | ![Befehlspalette](docs/screenshots/08-befehlspalette.png) **Befehlspalette** — `Strg+Umschalt+P` |
| ![Protokoll](docs/screenshots/09-protokoll.png) **Änderungsprotokoll** — Hash-Kette, lückenlos | ![Einstellungen](docs/screenshots/07-einstellungen.png) **Einstellungen** — Sprache, Farbe, Versand, Sicherheit |

## So funktioniert es

1. **Einstempeln** (`Strg+K`) → Aufgabe eintragen → Zeit läuft, Pausen werden automatisch erkannt.
2. **Kalender** zeigt Soll/Ist, Feiertage (alle 16 Länder), Urlaub, Krankheit, Gleittage.
3. **Monat abgeben** → Monat wird gesperrt → signierter Bericht per E-Mail oder Webhook ans Sekretariat.
4. **Administrator** verwaltet Team, Projekte, Budgets und Urlaubsanträge.

## Kurz & gut

- Rollen Administrator / Mitarbeiter, Arbeitszeitmodell je Person
- Gesetzliche Pausen (§ 4 ArbZG), Höchstarbeitszeit-Warnung
- Projektbudgets in Stunden und Geld mit Prognose
- Anmeldeverlauf, Sitzungen beenden, Cloudflare Turnstile bei Registrierung
- SQLite + AES-256-GCM, PBKDF2, Änderungsprotokoll mit Hash-Kette
- CSV-Export, Druck/PDF · Deutsch, English, Русский, Українська
- 174 JUnit-Tests (`./test.sh`)

UML-Diagramme: [docs/UML.md](docs/UML.md)
