# Stundenzettel starten — Anleitung

Diese Anleitung erklärt, wie Sie Stundenzettel aus dem Quellcode starten, testen und bei Bedarf als Installer bauen. Der ausführliche Build- und Einrichtungsleitfaden steht in [BUILD.md](BUILD.md).

---

## 1. Voraussetzungen

| Was | Hinweis |
|---|---|
| **JDK 22** oder neuer | Wird von den Skripten automatisch gesucht (siehe Abschnitt 6). Unter Windows wird es bei Bedarf automatisch heruntergeladen. |
| **Internetverbindung** | Nur beim allerersten Start: Der SQLite-Treiber (`sqlite-jdbc`) wird von Maven Central nach `lib/` geladen und per SHA-1 geprüft. Danach funktioniert alles offline. |
| `curl` (Linux/macOS) | Wird von `deps.sh` zum Herunterladen benötigt. |
| PowerShell (Windows) | Ist in Windows enthalten; wird von `run.cmd` genutzt. |

Maven ist **nicht** erforderlich. Weitere Bibliotheken werden nicht benötigt.

---

## 2. Schnellstart

### Windows

Doppelklick auf **`run.cmd`** im Projektordner — oder in der Eingabeaufforderung:

```bat
run.cmd
```

### Linux (Ubuntu/Debian/Fedora) und macOS

```bash
chmod +x run.sh      # nur beim ersten Mal
./run.sh
```

Das Skript erledigt der Reihe nach:

1. JDK 22 suchen (`find-jdk.sh` / `find-jdk.ps1`),
2. den SQLite-Treiber laden, falls er fehlt (`deps.sh` / `deps.ps1`),
3. den Quellcode nach `build/run` kompilieren,
4. die Ressourcen (Schriften, Übersetzungen) kopieren,
5. das Programm starten (`dev.yooproject.Main`).

**Mit Beispieldaten ausprobieren:** `run.cmd demo` bzw. `./run.sh demo` — Anmeldung `anna@demo.de` / `Demo-Zugang-2026`. Die Daten liegen getrennt in `build/demo-data`, die echten Daten bleiben unberührt.

Beim ersten Start legt das Programm den Datenordner an (siehe Abschnitt 7). **Das erste Konto, das Sie anlegen, wird automatisch Administrator.**

---

## 3. Start aus IntelliJ IDEA

1. `File → Open…` → Ordner `Stundenzettel` (mit der `pom.xml`) wählen.
2. `File → Project Structure → Project`: SDK = **22**, Language level = **22**.
3. Oben rechts die Konfiguration **Stundenzettel** auswählen und auf den grünen Pfeil klicken. Die Konfiguration kompiliert vor dem Start selbst.

Alternativ: `src/main/java/dev/yooproject/Main.java` öffnen → grüner Pfeil → **Run 'Main.main()'**.

**Entwicklungsdaten getrennt halten:** Unter `Run → Edit Configurations → VM options` einen eigenen Datenordner angeben, damit echte Daten unberührt bleiben:

```
-Dfile.encoding=UTF-8 -Dstundenzettel.home=C:\temp\sz-dev
```

**Fehler „Could not find or load main class dev.yooproject.Main“:** IntelliJ hat nicht kompiliert. Im Maven-Panel **Reload All Maven Projects** klicken, dann `Build → Rebuild Project`, danach die Konfiguration **Stundenzettel** erneut starten. Fehlt der Maven-Tab: Rechtsklick auf `pom.xml` → **Add as Maven Project**.

---

## 4. Start mit Maven (optional)

```bash
mvn package
java -jar target/Stundenzettel.jar
```

---

## 5. Tests ausführen

174 JUnit-Tests (Pausen, Überstunden, Salden, Feiertage, Stempeluhr, Budgets, Speicherung):

```bash
./test.sh        # Linux / macOS, ohne Maven
test.cmd         # Windows, ohne Maven
mvn test         # mit Maven
```

`test.sh` lädt beim ersten Mal zusätzlich JUnit nach `lib/test/`. Die SQLite-Tests werden automatisch übersprungen, wenn der Treiber fehlt.

---

## 6. Installer und portable Version bauen

```bash
./build.sh       # Linux / macOS  → dist/
build.cmd        # Windows        → dist\
```

| System | Ergebnis in `dist/` | Zusätzlich benötigt |
|---|---|---|
| Windows | `Stundenzettel\Stundenzettel.exe` (portabel), `.exe`- und `.msi`-Installer | WiX Toolset 3.14 (nur für die Installer) |
| Ubuntu/Debian | `Stundenzettel/bin/Stundenzettel` (portabel), `stundenzettel_*.deb` | `sudo apt install fakeroot` |
| Fedora/openSUSE | zusätzlich `.rpm` | `rpmbuild` |
| macOS | `Stundenzettel.app`, `.dmg` | Mac mit passendem Prozessor (arm64 / x64) |

Der Installer enthält eine eigene verkleinerte Java-Laufzeit — auf dem Zielrechner muss **kein** Java installiert sein.

Details, Verknüpfungen, SmartScreen/Gatekeeper und Signierung: siehe [BUILD.md](BUILD.md), Abschnitte 3–5.

### Automatische JDK-Suche

`run.*` und `build.*` suchen JDK 22 in dieser Reihenfolge: `JAVA_HOME`, `PATH`, `~/.jdks`, Program Files, Registry, danach eine tiefe Suche über die Laufwerke. Wird nichts gefunden, lädt das Windows-Skript Temurin 22 nach `%LOCALAPPDATA%\Stundenzettel-jdk`. Unter Linux/macOS installieren Sie das JDK selbst oder setzen `JAVA_HOME`:

```bash
sudo apt install openjdk-22-jdk                  # Ubuntu/Debian
brew install --cask temurin@22                   # macOS
export JAVA_HOME=/pfad/zum/jdk-22                # falls nicht gefunden
```

---

## 7. Wo liegen die Daten?

| System | Ordner |
|---|---|
| Windows | `%APPDATA%\Stundenzettel` |
| macOS | `~/Library/Application Support/Stundenzettel` |
| Ubuntu | `~/.local/share/stundenzettel` |

- Datenbank: `stundenzettel.db` (SQLite, jeder Datensatz AES-256-GCM-verschlüsselt).
- Schlüssel: `key.bin` — **ohne diese Datei sind die Daten nicht lesbar.**
- Protokolle: Unterordner `logs`.
- **Sicherung:** Programm schließen, dann den **gesamten Ordner** kopieren (immer mit `key.bin`).
- Eigenen Datenordner verwenden: `-Dstundenzettel.home=/pfad/zum/ordner`.
- Dateispeicher statt SQLite erzwingen (nur solange noch keine Datenbank existiert): `-Dstundenzettel.storage=files`.

---

## 8. Erste Schritte im Programm

1. Konto anlegen — das erste Konto ist **Administrator**.
2. Mitarbeiter registrieren sich selbst oder werden unter **Team → Mitarbeiter hinzufügen** angelegt (Einmalpasswort).
3. **Einstempeln** (`Strg+K`) → Aufgabe eingeben → die Zeit läuft. **Ausstempeln** mit derselben Taste.
4. Am Monatsende: **Monat abgeben** — der Monat wird gesperrt und ein signierter Bericht geht an das Sekretariat (Versand unter `Einstellungen → Versand` einrichten).
5. Urlaub: Tage im Kalender markieren → „Urlaub“ → der Administrator genehmigt oder lehnt unter **Urlaubsanträge** ab.

Wichtige Tastenkürzel: `Strg+Umschalt+P` (Befehlssuche), `Strg+L` (sperren), `Strg+E` (CSV-Export), `Strg+P` (Drucken/PDF), `F1` (alle Kürzel). Auf dem Mac gilt `Cmd` statt `Strg`.

---

## 9. Häufige Probleme

| Problem | Lösung |
|---|---|
| `Permission denied` bei `./run.sh` | `chmod +x run.sh build.sh test.sh deps.sh find-jdk.sh` |
| „JDK 22 nicht gefunden“ | JDK 22 installieren oder `JAVA_HOME` setzen; unter Windows lädt `run.cmd` es automatisch herunter (Internet nötig). |
| Download des SQLite-Treibers schlägt fehl | Internetverbindung, Proxy oder Firewall prüfen (Zugriff auf `repo1.maven.org`). Danach erneut starten. |
| „Prüfsumme … stimmt nicht“ | Der Download war beschädigt: Datei in `lib/` löschen und neu starten. |
| „Stundenzettel läuft bereits“ | Das Programm ist schon geöffnet oder liegt im Tray — dort beenden. |
| Programm startet nicht, Datenbank vorhanden, Treiber fehlt | Das ist Absicht (Schutz vor veralteten Dateien): `./deps.sh` bzw. `deps.ps1` ausführen, dann neu starten. |
| Tray-Symbol fehlt (Ubuntu/GNOME) | Erweiterung „AppIndicator and KStatusNotifierItem Support“ installieren; ohne sie funktioniert alles außer dem Tray-Symbol. |
| Umlaute falsch dargestellt | Mit `-Dfile.encoding=UTF-8` starten (in `run.*` und der IntelliJ-Konfiguration bereits gesetzt). |

Weitere Fehlerbilder (SMTP, Turnstile, WiX, `.deb`): [BUILD.md](BUILD.md), Abschnitt 13.

---

## 10. Projektübersicht

| Datei / Ordner | Zweck |
|---|---|
| `run.sh`, `run.cmd` | kompilieren und starten (`demo` = mit Beispieldaten) |
| `build.sh`, `build.cmd`, `build.ps1` | Installer und portable Version bauen |
| `test.sh`, `test.cmd` | alle Tests ausführen |
| `deps.sh`, `deps.ps1` | Bibliotheken von Maven Central laden |
| `find-jdk.sh`, `find-jdk.ps1` | JDK 22 suchen |
| `src/main/java` | Programmcode (`dev.yooproject`) |
| `src/main/resources` | Schriften, Übersetzungen (`i18n`: Deutsch, English, Русский, Українська) |
| `src/test/java` | JUnit-Tests |
| `docs/UML.md`, `docs/uml/` | UML-Diagramme (Mermaid + SVG) |
| `BUILD.md` | ausführlicher Build- und Einrichtungsleitfaden |
