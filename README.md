# Stundenzettel

Arbeitszeiterfassung für Windows, Ubuntu und macOS.

- Stempeluhr mit automatischer Pausenerkennung, Sollzeit- und Höchstarbeitszeit-Warnung
- Gesetzliche Pausen nach § 4 ArbZG, Feiertage aller 16 Bundesländer
- Rollen Administrator / Mitarbeiter, Arbeitszeitmodell je Person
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
