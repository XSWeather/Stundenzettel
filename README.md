# Stundenzettel

Arbeitszeiterfassung für Windows, Ubuntu und macOS.

- Stempeluhr mit automatischer Pausenerkennung, Sollzeit- und Höchstarbeitszeit-Warnung
- Gesetzliche Pausen nach § 4 ArbZG, Feiertage aller 16 Bundesländer
- Rollen Administrator / Mitarbeiter, Arbeitszeitmodell je Person
- Projektbudgets in Stunden und Geld, Stundensatz, Enddatum, Prognose, Auswertung je Person und Monat
- „Angemeldet bleiben“ mit IP-Bindung, Anmeldeverlauf mit Gerät und IP, Sitzungen beenden
- Cloudflare Turnstile („Ich bin kein Roboter“) bei der Registrierung, Selbstregistrierung abschaltbar
- Befehlspalette (Strg+Umschalt+P), gruppiertes Menü mit Kompaktmodus
- Speicherung in SQLite (JDBC), jeder Datensatz AES-256-GCM-verschlüsselt, automatischer Umzug aus den Dateien
- 174 JUnit-Tests für Pausen, Überstunden, Salden, Feiertage, Stempeluhr, Budgets und Speicherung (`mvn test` oder `./test.sh`)
- Verschlüsselte Ablage (AES-256-GCM), Passwort-Hashing mit PBKDF2
- Änderungsprotokoll mit Hash-Kette, Monatsabschluss mit Sperre
- Signierte Monatsberichte per E-Mail (SMTP) oder Webhook an das Sekretariat
- CSV-Export, Druck/PDF mit Unterschriftszeile
- Deutsch, English, Русский, Українська

Java 22, keine externen Abhängigkeiten.

```
./build.sh        # Linux / macOS
build.cmd         # Windows
```

Ausführliche Anleitung (Installer, Verknüpfung, Versand, Sicherheit): [BUILD.md](BUILD.md)
