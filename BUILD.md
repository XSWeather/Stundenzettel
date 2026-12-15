# Stundenzettel 2.5 — Build, Installer und Einrichtung

Arbeitszeiterfassung für Windows, Ubuntu und macOS: Stempeluhr, automatische Pausen, Schutz vor Überstunden, Rollen „Administrator/Mitarbeiter“, **Projektbudgets (Stunden und Geld)**, Änderungsprotokoll mit Hash-Kette, signierte Berichte, Versand an das Sekretariat per E-Mail oder API, **„Angemeldet bleiben“ mit IP-Bindung, Anmeldeverlauf, Registrierungsschutz durch Cloudflare Turnstile**. Oberfläche auf Deutsch, Englisch, Russisch und Ukrainisch.

> **Was ist neu** — siehe die Abschnitte [„Neu in 2.1“](#neu-in-21) und [„Neu in 2.2: SQLite, Tests, Git“](#neu-in-22-sqlite-tests-git) weiter unten in der Datei.

---

## 1. Voraussetzungen

| Was | Wofür | Woher |
|---|---|---|
| **JDK 22** (oder neuer) | Kompilieren und `jpackage` | [Adoptium Temurin 22](https://adoptium.net/temurin/releases/?version=22) oder Oracle OpenJDK 22 |
| **IntelliJ IDEA** (optional) | Starten und Debuggen | Community Edition genügt |
| **WiX Toolset 3.14** (nur Windows) | Installer `.exe` / `.msi` | [github.com/wixtoolset/wix3/releases](https://github.com/wixtoolset/wix3/releases) |
| **fakeroot** (nur Ubuntu) | `.deb`-Paket | `sudo apt install fakeroot` |

Es gibt keine Fremdbibliotheken — Maven lädt nichts herunter, der Build funktioniert auch ohne Internet.

Auf dem Zielrechner wird Java **nicht** benötigt: Der Installer enthält eine verkleinerte Laufzeitumgebung (~85 MB).

---

## 2. Start aus IntelliJ IDEA

1. `File → Open…` → Ordner `Stundenzettel` (mit der `pom.xml`).
2. `File → Project Structure → Project → SDK`: JDK 22 auswählen (bei Ihnen ist bereits `22` eingestellt).
3. `src/main/java/dev/yooproject/Main.java` öffnen → grüner Pfeil → **Run 'Main.main()'**.

Damit die „echten“ Daten bei der Entwicklung unberührt bleiben, geben Sie einen separaten Ordner an:
`Run → Edit Configurations → VM options`: `-Dstundenzettel.home=C:\temp\sz-dev`

jar-Build mit Maven: `mvn package` → `target/Stundenzettel.jar` (Start: `java -jar target/Stundenzettel.jar`).

---

### Fehler „Could not find or load main class dev.yooproject.Main“

Das bedeutet, dass IntelliJ das Programm gestartet hat, **ohne es zu kompilieren**: Der Ordner `target\classes` ist leer. Am Code liegt es nicht. Vorgehen:

1. Rechts im **Maven**-Panel auf **Reload All Maven Projects** klicken (Kreispfeile).
2. `File → Project Structure → Project`: SDK = **22**, Language level = **22**.
3. `Build → Rebuild Project`, dann unten auf „Build completed successfully“ warten.
4. Die Konfiguration **Stundenzettel** starten (sie steht oben rechts in der Liste und kompiliert vor dem Start selbst).

Fehlt der Maven-Tab: Rechtsklick auf `pom.xml` → **Add as Maven Project**.

Ausweichlösung ohne IntelliJ: Doppelklick auf **`run.cmd`** (Windows) oder `./run.sh` (Linux/macOS) — das Skript kompiliert und startet selbst. Mit **`run.cmd demo`** / `./run.sh demo` startet das Programm mit Beispieldaten. Eine ausführliche Anleitung finden Sie in [run.md](run.md).

## 3. Installer für Windows (.exe / .msi + Verknüpfung)

```bat
:: 1. JDK 22 und WiX 3.14 sind installiert, der Ordner WiX\bin steht im PATH
::    (der WiX-Installer trägt ihn selbst ein; Prüfung: candle -?)
:: 2. Im Projektordner:
build.cmd
```

Ergebnis in `dist\`:

| Datei | Was das ist |
|---|---|
| `Stundenzettel-2.5.0.exe` | Installer: Ordnerauswahl, **Desktop-Verknüpfung** (wird abgefragt), Eintrag im Startmenü |
| `Stundenzettel-2.5.0.msi` | dasselbe für Gruppenrichtlinien / Intune / SCCM |
| `Stundenzettel\Stundenzettel.exe` | portable Version ohne Installation (passt auf einen USB-Stick) |
| `Stundenzettel.jar` | zum Starten mit `java -jar` |

Die Installation erfolgt **ins Benutzerprofil** — Administratorrechte sind nicht nötig. Eine erneute Installation einer neuen Version aktualisiert die alte (feste `--win-upgrade-uuid` in `build.ps1`, bitte nicht ändern).

**Verknüpfung für die portable Version** (falls ohne Installer):

```powershell
$s = (New-Object -ComObject WScript.Shell).CreateShortcut("$env:USERPROFILE\Desktop\Stundenzettel.lnk")
$s.TargetPath = "$PWD\dist\Stundenzettel\Stundenzettel.exe"
$s.IconLocation = "$PWD\dist\Stundenzettel\Stundenzettel.exe,0"
$s.Save()
```

oder Rechtsklick auf `Stundenzettel.exe` → „Senden an → Desktop (Verknüpfung erstellen)“.

> **SmartScreen.** Eine nicht signierte `.exe` löst beim ersten Start die Warnung „Der Computer wurde durch Windows geschützt“ aus → „Weitere Informationen“ → „Trotzdem ausführen“. Damit die Warnung nicht erscheint, signieren Sie die Datei mit einem Codesignatur-Zertifikat:
> `signtool sign /fd SHA256 /tr http://timestamp.digicert.com /td SHA256 /a dist\Stundenzettel-2.5.0.exe`

---

## 4. Installer für Ubuntu / Debian (.deb)

```bash
sudo apt install openjdk-22-jdk fakeroot
chmod +x build.sh
./build.sh
sudo apt install ./dist/stundenzettel_*.deb
```

Nach der Installation erscheint „Stundenzettel“ im Anwendungsmenü (Kategorie „Büro“) und lässt sich an das Dock anheften. Das Programm wird nach `/opt/stundenzettel` installiert und mit `sudo apt remove stundenzettel` entfernt.

Ohne `.deb`: `dist/Stundenzettel/bin/Stundenzettel` — portable Version.

Unter Fedora/openSUSE baut das Skript bei vorhandenem `rpmbuild` zusätzlich ein `.rpm`.

---

## 5. Installer für macOS (.dmg)

```bash
brew install --cask temurin@22      # oder der Installer von adoptium.net
chmod +x build.sh
./build.sh
open dist/Stundenzettel-2.5.0.dmg   # in „Programme“ ziehen
```

Bauen Sie auf einem Mac mit demselben Prozessor wie bei den Anwendern (Apple Silicon → arm64, Intel → x64).

> **Gatekeeper.** Eine nicht signierte App beim ersten Start: Rechtsklick → „Öffnen“ → „Öffnen“. Für die Weitergabe ohne Warnungen wird eine Apple Developer ID benötigt: in `build.sh` `--mac-sign --mac-signing-key-user-name "Developer ID Application: …"` ergänzen und notarisieren (`xcrun notarytool submit … --wait`, danach `xcrun stapler staple`).

---

## 6. Neue Version

Ändern Sie `VERSION` in `build.sh`, `$Version` in `build.ps1` und `<version>` in der `pom.xml` (Format `2.1.0`) und bauen Sie neu. Die Daten der Benutzer bleiben unberührt.

---

## 7. Erster Start und Rollen

1. Das zuerst angelegte Konto wird automatisch **Administrator** (Sekretariat / Leitung).
2. Mitarbeiter registrieren sich selbst auf demselben Rechner (lokal: E-Mail + Passwort) — oder, falls der Administrator die Selbstregistrierung abgeschaltet hat, legt der Administrator sie an: **Team → Mitarbeiter hinzufügen** (es wird ein Einmalpasswort vergeben, das die Person bei der ersten Anmeldung durch ein eigenes ersetzen muss).
3. Im Bereich **Team** sieht der Administrator alle: wer gerade arbeitet, Stunden im Monat, Saldo, Monatsstatus. Ebenfalls dort: Stundenzettel eines Mitarbeiters ansehen, **Arbeitszeitmodell** (Wochenstunden, Arbeitstage, Urlaub, Bundesland), Passwort zurücksetzen (Einmalpasswort), deaktivieren, zum Administrator machen.
4. Ein Mitarbeiter kann seine Sollzeit nicht selbst ändern — nur der Administrator.

**Arbeitstag eines Mitarbeiters:** „Einstempeln“ → Beschreibung der Aufgabe („Woran arbeiten Sie?“) → die Zeit läuft. Bei Inaktivität über die eingestellte Dauer (standardmäßig 10 Min.) geht die Zeit automatisch in die Pause; bei der Rückkehr fragt das Programm, ob diese Zeit als Pause oder als Arbeit zählen soll. Ist die Sollzeit erreicht, erscheint ein Hinweis; 15 Minuten vor dem Maximum (10 Std.) kommt eine Warnung; auf Wunsch wird automatisch beendet. Fehlt beim Ausstempeln die gesetzliche Pause nach § 4 ArbZG (30 Min. nach 6 Std., 45 Min. nach 9 Std.), wird sie automatisch abgezogen.

**Monatsende:** „Monat abgeben“ → der Monat wird gesperrt → ein signierter Bericht geht an das Sekretariat. Ein abgegebener Monat lässt sich nur ändern, wenn der Administrator ihn wieder öffnet (das wird protokolliert).

---

## 8. Berichtsversand an das Sekretariat

`Einstellungen → Versand` (nur für Administratoren sichtbar). Die Schaltfläche **„Testbericht senden“** prüft die Einstellungen sofort.

### E-Mail (SMTP)

| Anbieter | Server | Port | Verschlüsselung | Passwort |
|---|---|---|---|---|
| Gmail / Google Workspace | `smtp.gmail.com` | 465 | SSL/TLS | App-Passwort (2FA erforderlich) |
| Microsoft 365 / Outlook | `smtp.office365.com` | 587 | STARTTLS | beim Postfach muss „Authenticated SMTP“ aktiviert sein (siehe Hinweis unten) |
| IONOS | `smtp.ionos.de` | 587 | STARTTLS | Postfach-Passwort |
| Strato | `smtp.strato.de` | 465 | SSL/TLS | Postfach-Passwort |
| Yandex | `smtp.yandex.ru` | 465 | SSL/TLS | App-Passwort |

> **Microsoft 365.** Microsoft schaltet die Anmeldung per Passwort (Basic Auth) für SMTP schrittweise ab: Ende Dezember 2026 ist sie standardmäßig deaktiviert, der Tenant-Administrator kann sie jedoch wieder aktivieren; das endgültige Abschaltdatum will Microsoft in der zweiten Hälfte 2027 bekanntgeben. Liegt Ihr Postfach bei Microsoft 365, ist der Modus **API / Webhook** (z. B. über Power Automate) oder ein separates Postfach bei einem anderen Anbieter ausschließlich für den Berichtsversand die zuverlässigere Wahl.

Es können mehrere Empfänger durch Komma getrennt angegeben werden. Die E-Mail enthält eine Zusammenfassung, eine `CSV`-Datei (öffnet sich in Excel) und ein signiertes `JSON`. Das Serverzertifikat wird zusammen mit dem Hostnamen geprüft.

### API / Webhook (für Buchhaltung, HR-System, n8n, Zapier u. Ä.)

Der Bericht wird per `POST`-Anfrage an Ihre HTTPS-Adresse gesendet:

```
Content-Type: application/json
Authorization: Bearer <API-Schlüssel>
X-Stundenzettel-Signature: sha256=<HMAC-SHA256 des Anfragekörpers mit dem Signaturschlüssel>
```

Signaturprüfung auf der Serverseite (Python):

```python
import hmac, hashlib
def valid(body: bytes, header: str, secret: str) -> bool:
    expected = "sha256=" + hmac.new(secret.encode(), body, hashlib.sha256).hexdigest()
    return hmac.compare_digest(expected, header)
```

Ein einfaches `http://` ist nur für `localhost` erlaubt — Daten über Mitarbeiter gehen nie unverschlüsselt über das Netzwerk.

### Echtheit eines Berichts prüfen

`Team → Bericht prüfen…` → die `.json`-Datei aus der E-Mail auswählen. Das Programm zeigt, ob die Datei verändert wurde, wie viele Einträge mit der Stempeluhr, wie viele manuell erfasst und wie viele nachträglich korrigiert wurden.

---

## 9. Wo die Daten liegen

| System | Ordner |
|---|---|
| Windows | `%APPDATA%\Stundenzettel` |
| macOS | `~/Library/Application Support/Stundenzettel` |
| Ubuntu | `~/.local/share/stundenzettel` |

- Das Speichern erfolgt **automatisch**: 0,4 s nach jeder Änderung, beim Minimieren des Fensters, beim Beenden, beim Herunterfahren des Rechners und beim Abmelden der Sitzung.
- Das Schreiben ist atomar: zuerst in eine temporäre Datei, die vorherige Version bleibt als `.bak` erhalten. Ist eine Datei beschädigt, stellt das Programm sie aus der `.bak` wieder her und legt die beschädigte Datei beiseite.
- Fehlerprotokolle: Unterordner `logs`.
- Seit Version 2.2 liegen alle Datensätze in einer einzigen Datenbank **`stundenzettel.db`** (SQLite), jeder Datensatz ist weiterhin mit AES-256-GCM verschlüsselt. Fenstereinstellungen (`ui.properties`), Schlüssel (`key.bin`) und Protokolle bleiben Dateien.
- **Sicherung / Umzug auf einen anderen Rechner:** den **gesamten Ordner** kopieren (unbedingt mit `key.bin` — ohne diese Datei lassen sich die Daten nicht entschlüsseln). Das Programm vorher schließen.

---

## 10. Sicherheit — was geschützt ist und wo die Grenze liegt

| Maßnahme | Wirkung |
|---|---|
| Passwörter: PBKDF2-SHA256, 600 000 Iterationen, Salt | Passwörter liegen nirgends im Klartext vor |
| Sperre nach 5 Fehlversuchen (30 Sek., danach länger) | Schutz vor Durchprobieren |
| Daten: AES-256-GCM, der Dateiname fließt in die Prüfung ein | die Datei lässt sich nicht lesen und nicht in einem Editor ändern; die Datei eines Mitarbeiters kann nicht einem anderen untergeschoben werden |
| Änderungsprotokoll mit SHA-256-Kette | Löschen oder Ändern eines Protokolleintrags fällt sofort auf („Protokoll ab Eintrag N beschädigt“) |
| Einträge sind mit „Stempeluhr“ / „manuell“ markiert | manuelle Änderungen und nachträgliche Korrekturen sind im Bericht sichtbar |
| Arbeitszeit in der Zukunft kann nicht erfasst werden | — |
| Abgegebener Monat ist gesperrt | ändern kann nur der Administrator, und das wird protokolliert |
| Berichte sind mit HMAC-SHA256 signiert | das Sekretariat erkennt jede Änderung an der Datei |
| „Angemeldet bleiben“: zufälliges 256-Bit-Token, im Verlauf wird nur dessen SHA-256 gespeichert, das Token wird bei jedem Start erneuert | eine gestohlene Kopie des Verlaufs nützt nichts; das alte Token funktioniert nicht mehr |
| Bindung der gespeicherten Anmeldung an die IP (lokal oder extern) | von einer anderen IP aus — wieder Passwort |
| Passwortänderung/-zurücksetzung, Deaktivierung des Kontos, „Sitzung beenden“ | alle gespeicherten Anmeldungen dieser Person sind sofort ungültig |
| Anmeldeverlauf einschließlich fehlgeschlagener Versuche (IP, Gerät, Betriebssystem) | man sieht, wer sich wann und von wo anzumelden versuchte |
| Cloudflare Turnstile bei der Registrierung, Token-Prüfung auf dem Cloudflare-Server (siteverify) | Bots legen keine Konten an |
| Selbstregistrierung kann abgeschaltet werden | neue Konten nur über den Administrator |
| Einmalpasswort nach dem Zurücksetzen → Änderungspflicht bei der Anmeldung | der Administrator kennt das endgültige Passwort des Mitarbeiters nicht |
| Passwörter: mindestens 10 Zeichen, Groß- und Kleinbuchstaben und Ziffern, einfache Muster sind verboten („Password123“, „qwertz…“, Wiederholungen), höchstens 256 Zeichen | — |
| Alle Texte von Benutzern werden bereinigt (HTML in Swing-Beschriftungen, Steuer- und Bidi-Zeichen) | in Name oder Projekt lässt sich keine „HTML-Falle“ einschleusen |

**Ehrlich zur Grenze:** Solange das Programm nur lokal läuft, liegt der Verschlüsselungsschlüssel (`key.bin`) auf demselben Rechner. Ein gewöhnlicher Benutzer kann nichts fälschen, eine Person mit Windows-Administratorrechten und Programmierkenntnissen theoretisch schon. Fälschungen ganz auszuschließen ist nur mit einem zentralen Server möglich: Jede Buchung geht sofort dorthin, und der Signaturschlüssel liegt nur beim Sekretariat. Das Format der Berichte und des Webhooks ist darauf schon ausgelegt, sodass der Umstieg auf einen Server keinen Umbau des Clients erfordert.

---

## 11. Rechtliches (Deutschland)

Die Arbeitszeiterfassung ist Pflicht (Beschluss des BAG vom 13.09.2022). Die automatische Aktivitätserkennung ist jedoch eine Verarbeitung personenbezogener Daten: Gibt es einen **Betriebsrat**, ist dessen Zustimmung erforderlich (§ 87 Abs. 1 Nr. 6 BetrVG), und die Mitarbeiter müssen informiert werden (Art. 13 DSGVO). Die Inaktivitätsschwelle lässt sich auf 0 setzen (`Einstellungen → Organisation`) — dann überwacht das Programm Maus und Tastatur überhaupt nicht.

---

## 12. Tastenkürzel

| Tasten | Aktion |
|---|---|
| `Strg+Umschalt+P` | Befehle und Suche (jede Aktion über ihren Namen) |
| `Strg+1` … `Strg+6` | Menübereiche |
| `Strg+B` | Seitenmenü ein-/ausklappen |
| `Strg+K` | Einstempeln / Ausstempeln |
| `Strg+N` | neuer Eintrag |
| `Strg+Z` / `Strg+Y` | rückgängig / wiederholen |
| `Strg+Umschalt+C` / `Strg+Umschalt+V` | Tag kopieren / einfügen |
| `Strg+T` | heute |
| `Alt+←` / `Alt+→` | einen Monat zurück / vor |
| `Strg+E` | CSV-Export |
| `Strg+P` | Drucken / PDF |
| `Strg+,` | Einstellungen |
| `F1` | Liste der Tastenkürzel |

Im Kalender: Pfeiltasten, `Umschalt`+Pfeiltasten — einen Bereich markieren (z. B. zwei Wochen Urlaub in einem Schritt per Rechtsklick), `Bild↑`/`Bild↓`, `Pos1`, `Entf`, `Eingabe`. Auf dem Mac gilt `Cmd` statt `Strg`.

---

## 13. Wenn etwas nicht klappt

| Symptom | Lösung |
|---|---|
| „Stundenzettel läuft bereits“ | das Programm ist in einem anderen Fenster geöffnet oder hängt im Tray — dort schließen |
| „Datei wurde außerhalb des Programms verändert“ | den Ordner aus der Sicherung wiederherstellen; die beschädigte Datei liegt daneben mit der Endung `.tampered-…` |
| `jpackage` meckert über WiX | WiX **3.14** installieren, Terminal neu starten, `candle -?` prüfen |
| `.deb` lässt sich nicht bauen | `sudo apt install fakeroot` |
| Test-E-Mail: `535 Authentication failed` | bei Gmail/Yandex wird ein App-Passwort benötigt; bei Microsoft 365 SMTP AUTH für das Postfach aktivieren |
| Test-E-Mail: `550 5.7.30 Basic authentication is not supported` | Microsoft 365 hat die Passwortanmeldung abgeschaltet — im Tenant aktivieren oder auf Webhook umstellen |
| Test-E-Mail: `PKIX path building failed` | das Zertifikat des Servers ist ungültig — den richtigen Hostnamen verwenden |
| „Sie sind von einer neuen IP-Adresse verbunden“ beim Start | die IP-Bindung hat gegriffen — mit Passwort anmelden; abschaltbar unter `Einstellungen → Sicherheit` |
| „Ich bin kein Roboter“ meldet `hostname-mismatch` | im Cloudflare-Panel ist beim Widget der Hostname `127.0.0.1` nicht eingetragen |
| „Ich bin kein Roboter“: `invalid-input-secret` | falscher Secret Key; im Cloudflare-Panel neu kopieren |
| „Ich bin kein Roboter“: „Cloudflare nicht erreichbar“ | kein Internet oder Proxy/Firewall blockiert: Zugriff auf `challenges.cloudflare.com` erforderlich |
| Tray-Symbol nicht sichtbar (Ubuntu/GNOME) | die Erweiterung „AppIndicator and KStatusNotifierItem Support“ installieren; ohne sie funktioniert alles, nur eben ohne Tray |

---

## 14. Code-Struktur

```
dev.yooproject
├── Main, Logs                 Start, Protokollierung
├── i18n                       Sprachen, Datumsformate
├── model                      unveränderliche Records: Einträge, Tage, Vertrag, Benutzer, Protokoll,
│                              Projekt mit Budget, Sitzung, Sicherheitseinstellungen, Textbereinigung (Text)
├── security                   PBKDF2, AES-GCM, Passwortrichtlinie, Installationsschlüssel,
│                              Turnstile (lokale Seite + siteverify), IP-/Geräteerkennung
├── storage                    verschlüsselter Speicher, atomares Schreiben, Instanzsperre
├── service                    Stundenzettel (Rückgängig, Sperren, Protokoll), Uhr, ArbZG-Regeln, Feiertage, Anmeldung,
│                              Sitzungen und „Angemeldet bleiben“, Berechnung der Projektbudgets
├── export                     CSV, signierte Berichte, Signaturprüfung
├── delivery                   SMTP-Client (SSL/STARTTLS), Webhook
└── ui                         Fluent-Oberfläche: Theme, Animationen, eigene Elemente, Fenster und Seiten
```

## Automatische JDK-Suche

`run.cmd`, `build.cmd`, `run.sh` und `build.sh` suchen JDK 22 selbstständig auf dem Rechner (JAVA_HOME, PATH, `~/.jdks`, Program Files, Registry, danach eine tiefe Suche über die Laufwerke). Ist kein passendes JDK vorhanden, lädt das Skript unter Windows Temurin 22 nach `%LOCALAPPDATA%\Stundenzettel-jdk` herunter. WiX wird ebenfalls automatisch gesucht.

In IntelliJ IDEA: `File → Project Structure → Project → SDK` — wählen Sie das gefundene JDK 22 (oder `Add SDK → Download JDK`).

---

## Neu in 2.1

### Projektbudgets

`Projekte und Budget` (im Menü links, `Strg+2`). Für jedes Projekt legt der Administrator fest (Schaltfläche **Neues Projekt** / **Projekt bearbeiten**, auch unter `Struktur`):

| Feld | Bedeutung |
|---|---|
| Stundenbudget | wie viele Stunden insgesamt für das Projekt aufgewendet werden dürfen (0 — kein Limit) |
| Budget (Betrag) + Währung | wie viel Geld für das Projekt bereitsteht |
| Stundensatz | was eine Stunde kostet; daraus werden die Kosten und „für wie viele Stunden das Budget reicht“ berechnet |
| Abgabetermin | für die Prognose „wie viel bis zum Termin verbraucht sein wird“ |
| Archiviert | das Projekt wird für neue Einträge nicht mehr angeboten, bereits erfasste Zeit bleibt erhalten |

Sind sowohl Stunden als auch Geld festgelegt, gilt das **strengere** Limit. Die Zeit wird über alle Mitarbeiter summiert (einschließlich eines laufenden Timers). Eine Umbenennung lässt bereits erfasste Zeit nicht verloren gehen — der alte Name wird gemerkt.

Die Seite zeigt: erfasste Stunden, Kosten, Gesamtbudget und Rest; eine Projektliste mit Balken (grün < 80 %, gelb 80–100 %, rot > 100 %); für das gewählte Projekt — das Tempo der letzten 30 Tage, das Datum, an dem das Budget aufgebraucht ist, die Prognose zum Termin, Stunden nach Monaten und nach Mitarbeitern. **Budgets exportieren** — CSV für Excel. Mitarbeiter sehen nur ihre eigenen Projekte und nur Stunden, kein Geld.

Beim Beginn der Arbeit an einem Projekt, dessen Budget zu ≥ 80 % verbraucht ist, erscheint eine Warnung; im Menü neben „Projekte und Budget“ steht ein Zähler der problematischen Projekte.

### Anmeldung ohne erneute Passworteingabe und IP-Bindung

Auf dem Anmeldebildschirm gibt es das Häkchen **„Angemeldet bleiben (30 Tage, an dieser IP)“**. Das Schließen des Programms beendet die Sitzung nicht mehr: Beim nächsten Start erfolgt die Anmeldung automatisch. Die Schaltfläche „Abmelden“ beendet die Sitzung ausdrücklich.

`Einstellungen → Sicherheit`:

- **Angemeldet bleiben: N Tage** (0 — Funktion ausgeschaltet). Die Frist verlängert sich bei jedem Start.
- **An IP-Adresse binden.** Die gespeicherte Anmeldung funktioniert nur im selben Netzwerk: Mindestens eine lokale IP (LAN/WLAN) oder die externe IP stimmt überein. Andernfalls verlangt das Programm das Passwort und erklärt, warum.
- **Externe IP ermitteln** — eine Anfrage an `https://www.cloudflare.com/cdn-cgi/trace` bei der Anmeldung (standardmäßig aus; ohne sie werden die lokalen Adressen verwendet).
- **Anmeldeverlauf N Tage aufbewahren.**

### Anmeldeverlauf

`Anmeldeverlauf` (`Strg+6` beim Administrator, `Strg+3` beim Mitarbeiter): jede Anmeldung — Zeit, Verfahren (Passwort / automatisch / Registrierung), Gerät und Betriebssystem, externe und lokale IP, wann und warum sie endete (Abmeldung, Programm geschlossen, Frist abgelaufen, neue IP, Passwort geändert, manuell beendet). Auch fehlgeschlagene Anmeldeversuche werden festgehalten. Jede offene Sitzung lässt sich **beenden** — auf diesem Gerät wird dann wieder das Passwort verlangt. Der Administrator sieht alle und kann alle Sitzungen eines Mitarbeiters beenden (auch über die Schaltfläche **Anmeldungen** unter `Team`).

### Cloudflare Turnstile („Ich bin kein Roboter“) bei der Registrierung

1. [dash.cloudflare.com](https://dash.cloudflare.com/) → **Turnstile** → **Add widget**. Modus — *Managed*. Unter **Hostnames** `127.0.0.1` eintragen (die Prüfseite wird lokal im Browser geöffnet).
2. **Site key** und **Secret key** nach `Einstellungen → Sicherheit → Bot-Schutz` kopieren, **Turnstile verwenden** einschalten, **Jetzt prüfen** klicken.
3. Zum Ausprobieren ohne Cloudflare-Konto gibt es die Schaltfläche **Testschlüssel einfügen** (offizielle Dummy-Schlüssel von Cloudflare, sie bestehen immer).

So funktioniert es: Das Programm startet einen Webserver ausschließlich auf `127.0.0.1` mit zufälligem Port und zufälligem Pfad, öffnet die Seite mit dem Widget im Standardbrowser, erhält ein Token und prüft es bei `challenges.cloudflare.com/turnstile/v0/siteverify` mit dem geheimen Schlüssel (zusätzlich werden `action` und `hostname` geprüft). Der Durchlass ist einmalig und 5 Minuten gültig. Der Server akzeptiert nur Anfragen mit dem richtigen `Host`, liefert eine strenge CSP und schaltet sich nach 10 Minuten ab. Für das erste (Administrator-)Konto ist die Prüfung nicht nötig.

Wird die Selbstregistrierung gar nicht gebraucht, schalten Sie **Selbstregistrierung erlauben** aus: Dann verschwindet die Schaltfläche „Neues Konto“, und Konten legt der Administrator an.

### Menü

- Die Bereiche sind gruppiert („Arbeit“, „Verwaltung“, „Konto“), die Einträge zeigen Tastenkürzel, bei „Zeiterfassung“ die laufende Zeit, bei „Projekte und Budget“ die Zahl problematischer Projekte.
- **Suche und Befehle** (`Strg+Umschalt+P` oder das Feld „Suchen…“ oben): einfach lostippen — „Export“, „Pause“, „neues Projekt“, „Sicherheit“… und Enter.
- Mini-Timer unten im Menü: Status, Zeit und Schaltfläche Pause/Fortsetzen.
- Profilmenü (Klick auf den Namen): Konto, Passwort ändern, Anmeldeverlauf, Tastenkürzel, Abmelden.
- **Kompaktmodus** — nur Symbole (`Strg+B` oder die Schaltfläche neben dem Logo), wird gespeichert.
- Vollständige Bedienung per Tastatur: Pfeiltasten, Pos1/Ende, Enter, sichtbarer Fokusrahmen.

### Build

Das Modul `jdk.httpserver` wurde zur verkleinerten Laufzeitumgebung hinzugefügt (für Turnstile erforderlich) — in `build.sh` und `build.ps1` bereits eingetragen. Das Datenformat ist abwärtskompatibel: Daten aus 2.0 lassen sich ohne Migration öffnen.

---

## Neu in 2.2: SQLite, Tests, Git

### Speicherung in der SQLite-Datenbank (JDBC)

Die Daten liegen jetzt in einer einzigen Datei `stundenzettel.db` im Datenordner (Treiber `org.xerial:sqlite-jdbc` 3.54.1.0, Anbindung über Standard-JDBC).

| Tabelle | Inhalt |
|---|---|
| `records` | aktuelle Version jedes Datensatzes: Benutzer, Organisation, Struktur, Sitzungen, Stundenzettel jedes Mitarbeiters |
| `record_history` | 10 vorherige Versionen jedes Datensatzes + als beschädigt beiseitegelegte Datensätze |
| `meta` | Datum der Schemaerstellung, Datum der Übernahme aus den Dateien |

Warum die Datensätze verschlüsselt und nicht in „offenen Spalten“ gespeichert werden: Die Datenbankdatei lässt sich mit jedem SQLite-Editor öffnen, und dann wären Stunden, Namen und Sitzungen sichtbar und veränderbar. Deshalb steht in jeder Zeile derselbe verschlüsselte Block, der früher in der `.dat`-Datei lag, und der Name des Datensatzes fließt in die Echtheitsprüfung ein (eine Zeile lässt sich nicht einem anderen Mitarbeiter „umhängen“). SQLite liefert dabei echte Transaktionen (WAL, `synchronous=FULL`), eine Versionshistorie und eine einzige Datei für die Sicherung. Die Schemaversion steht in `PRAGMA user_version` — für künftige Strukturänderungen.

**Der Umstieg von 2.0/2.1 erfolgt automatisch.** Beim ersten Start werden alle `*.dat` (und `*.bak`) in einer Transaktion in die Datenbank übernommen, danach werden die Dateien in den Ordner `files-before-sqlite-<Datum>` verschoben (nicht gelöscht). Geht etwas schief, genügt es, `stundenzettel.db` zu löschen und die Dateien aus diesem Ordner zurückzulegen.

- Der Treiber wird von den Skripten `run.*`, `build.*`, `test.*` automatisch heruntergeladen (Skript `deps.sh` / `deps.ps1`, in den Ordner `lib/`, mit SHA-1-Prüfung gegen Maven Central). In IntelliJ/Maven wird er über die `pom.xml` eingebunden.
- Fehlt der Treiber und gibt es noch keine Datenbank, arbeitet das Programm wie früher mit Dateien. Gibt es die Datenbank bereits, aber keinen Treiber, **weigert** sich das Programm mit einer verständlichen Meldung zu starten (sonst würde es veraltete Dateien anzeigen).
- Dateien erzwingen: `-Dstundenzettel.storage=files` (nur solange es keine Datenbank gibt).
- Unter `Einstellungen → Über das Programm` sehen Sie, welcher Speicher verwendet wird.

### JUnit-Tests

`src/test/java` — 174 Tests mit JUnit Jupiter (JUnit 6.1.3):

| Klasse | Was geprüft wird |
|---|---|
| `TimeEntryTest` | Dauer, Pausen, Nachtschichten über Mitternacht, Abschneiden der Sekunden, Eingabefehler |
| `WorkDayTest`, `DurationsTest`, `ContractTest` | Tagessummen, Formate `8:30` / `−1:30` / `7,50`, Tagessoll (38,5 Std. → 7:42, 20 Std. auf 3 Tage → 6:40) |
| `WorkTimeRulesTest` | § 4 ArbZG: Grenzen 6:00 / 6:01 / 9:00 / 9:01, Lücken ≥ 15 Min. als Pause, Überschneidungen, 10-Std.-Limit |
| `TimesheetBalanceTest` | Soll im Dezember 2026 (176 Std.), Überstunden, Urlaub, Krankheit, Gleittag, Arbeit am Wochenende/Feiertag, Teilzeit, Bayern vs. NRW, Sperre eines abgegebenen Monats, Rückgängig/Wiederholen |
| `TimeClockTest` | Autopause 30/45 Min., eigene Pause, Auffüllen einer kurzen Pause, Kappung bei 10 Std., Autostopp, Inaktivität, vergessenes Ausstempeln (23:59) |
| `HolidayCalendarTest` | Ostern (2024–2285), Feiertage NRW 2026, bundesweite Feiertage in allen 16 Ländern, regionale (6.1., 8.3., 31.10.), Buß- und Bettag |
| `ProjectBudgetsTest` | Summe über Personen + laufender Timer, Ampel 80 %/100 %, Geld → Stunden, Rundung, Umbenennung, Prognose, Betragsauswertung |
| `SessionServiceTest` | „Angemeldet bleiben“, IP-Bindung, externe IP, 30-Tage-Frist mit gleitender Verlängerung, Passwort-Reset, Fehlversuche |
| `PasswordAndTextTest` | Passwortregeln, PBKDF2, Textbereinigung |
| `StorageTest` | Dateien und SQLite: Schreiben/Lesen, Wiederherstellung aus der vorherigen Version, Schutz vor Vertauschen von Datensätzen, 10 Versionen, Übernahme aus Dateien, Schutz vor Path Traversal und SQL-Injection im Namen |

Start:

```bash
mvn test          # über Maven (IntelliJ: Rechtsklick auf src/test/java → Run 'All Tests')
./test.sh         # ohne Maven: lädt JUnit und Treiber herunter, baut und startet (Windows: test.cmd)
```

Die SQLite-Tests werden automatisch übersprungen, wenn der Treiber nicht im Classpath liegt.

### Git und GitHub

Das Projekt wird in Git geführt (Branch `main`), Verlauf:

```
2.0  initial import
2.1  project budgets, sign-in sessions, Turnstile, new menu
2.2  storage in SQLite via JDBC
2.2  JUnit tests for time calculations
2.2  docs
```

Veröffentlichung auf GitHub (erfordert die [GitHub CLI](https://cli.github.com/)):

```bash
gh auth login
gh repo create Stundenzettel --private --source . --remote origin --push
```

Oder ohne `gh`: auf github.com ein leeres Repository anlegen (ohne README), dann

```bash
git remote add origin https://github.com/<Benutzername>/Stundenzettel.git
git push -u origin main
```

`lib/`, `build/`, `dist/`, `target/`, die Datenbanken `*.db` und Protokolle gelangen nicht ins Repository (`.gitignore`). Der Schlüssel `key.bin` und die Daten liegen außerhalb des Projektordners, aber sicherheitshalber gilt: **Nehmen Sie den Datenordner niemals in das Repository auf.**

---

## Neu in 2.3: Anmeldung, Abmeldung, Sperre, .exe-Build

**Anmeldung**
- „Weiter als“ — Schaltflächen mit den Personen, die sich schon auf diesem Rechner angemeldet haben (Rechtsklick — aus der Liste entfernen).
- Warnung „Feststelltaste ist aktiv“ beim Passwortfeld.
- Nach 5 falschen Versuchen — Countdown bis zum nächsten Versuch, die Schaltfläche „Anmelden“ ist inaktiv.
- „Passwort vergessen?“ — erklärt, wie man beim Administrator ein Einmalpasswort bekommt.

**Sperre** (`Strg+L`, Eintrag „Sperren“ im Menü und im Profilmenü)
- Der Stundenzettel wird verborgen, der Timer läuft weiter; entsperrt wird mit dem Passwort. Falsche Versuche gehen in den Anmeldeverlauf und in die gemeinsame Sperre ein.
- Automatische Sperre nach N Minuten ohne Tastatur und Maus: `Einstellungen → Sicherheit` (standardmäßig 15, 0 — aus). Während der Sperre wird die Inaktivität des Timers weiterhin erkannt, die Frage „Als Pause zählen?“ erscheint nach dem Entsperren.

**Abmeldung**
- Läuft der Timer: „Timer stoppen und abmelden“ / „Abmelden, Timer läuft weiter“ / „Abbrechen“.
- „Benutzer wechseln“ im Profilmenü und in der Befehlssuche.
- Nach dem Abmelden bestätigt der Anmeldebildschirm, dass die gespeicherte Anmeldung auf diesem Rechner gelöscht wurde.

### Fertige Stundenzettel.exe

`build.cmd` erzeugt in `dist\Stundenzettel\` eine **portable Version**: `Stundenzettel.exe` mit eingebettetem Java — auf dem Zielrechner muss nichts installiert werden, der Ordner lässt sich komplett kopieren. Mit WiX 3.14 entstehen zusätzlich die Installer `.exe`/`.msi`.

Automatisch auf GitHub: `.github/workflows/build.yml` startet bei jedem Push die Tests (Linux) und baut die Windows-Version; das ZIP mit `Stundenzettel.exe` finden Sie im Tab **Actions → Build → Artifacts**.


---

## Neu in 2.4: Urlaubsanträge und UML

**Urlaubsanträge.** Der Mitarbeiter markiert Tage im Kalender → „Urlaub“. Die Tage werden **grau — „Urlaub (ausstehend)“** und zählen vorerst wie normale Arbeitstage (das Soll sinkt nicht). Beim Administrator erscheint im Menü der Eintrag **„Urlaubsanträge“** mit Zähler: Name, Zeitraum, Zahl der Arbeitstage, Resturlaub des Jahres vor und nach der Genehmigung.
- **Genehmigen** → die Tage werden zu echtem Urlaub (grün), das Soll sinkt.
- **Ablehnen** (mit Begründung) → normale Arbeitstage, die Begründung wird in der Tagesnotiz festgehalten.
- Bei der nächsten Anmeldung erhält der Mitarbeiter eine Benachrichtigung über die Entscheidung. Alle Änderungen landen im Änderungsprotokoll des Mitarbeiters. Administratoren tragen sich Urlaub sofort ein, ohne Antrag.

**UML** — `docs/UML.md` (Pakete, Modell, Services/Speicher, Oberfläche, Szenario Urlaubsantrag); Mermaid-Quellen und fertige SVGs liegen in `docs/uml/`. Die Diagramme wurden aus dem Quellcode erzeugt.


---

## Neu in 2.5: Demo-Modus und Screenshots

- **Demo-Modus:** `run.cmd demo` (Windows) bzw. `./run.sh demo` (Linux/macOS) legt in `build/demo-data` ein Beispielteam an — 4 Personen, 4 Projekte mit Budgets, rund 75 Tage Zeiten, ein offener Urlaubsantrag. Anmeldung: `anna@demo.de` / `Demo-Zugang-2026` (Administrator; ebenso `max@`, `lena@`, `tom@demo.de`). Die echten Daten bleiben unberührt; zum Zurücksetzen den Ordner `build/demo-data` löschen. Technisch: `-Dstundenzettel.demo=true` (+ `-Dstundenzettel.home=…`), Code in `dev.yooproject.demo.DemoData`.
- **Screenshots** in `docs/screenshots/` (aus dem Demo-Modus erzeugt) und im README.
- `run.cmd` / `run.sh` starten jetzt mit `-Dfile.encoding=UTF-8`.
- README gekürzt, neue Kurzanleitung [run.md](run.md).
