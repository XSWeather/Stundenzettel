# UML: Architektur von Stundenzettel

Die Diagramme wurden aus dem Quellcode generiert (`docs/uml/*.mmd`, Mermaid-Format – GitHub zeigt sie direkt im Browser an, IntelliJ mit dem Mermaid-Plugin).

**Legende:** `<|--` Vererbung, `<|..` Implementierung einer Schnittstelle, `*--` Klasse hält ein Objekt in einem Feld (Komposition), `o--` hält eine Referenz, `..>` verwendet (ruft auf, erzeugt, nimmt als Parameter entgegen).

## 1. Pakete – wer hängt von wem ab

Die Abhängigkeiten verlaufen von oben nach unten: Oberfläche → Services → Speicher → Sicherheit → Modell. Das Modell hängt von nichts ab.

```mermaid
flowchart LR
  app["app<br/>Main"] --> ui
  app --> storage
  app --> service
  ui["ui<br/>Swing: Fenster, Seiten"] --> service
  ui --> storage
  ui --> export
  ui --> delivery
  ui --> security
  ui --> i18n
  delivery["delivery<br/>SMTP, Webhook"] --> export
  export["export<br/>CSV, signierter Bericht"] --> service
  service["service<br/>Stundenzettel, Zeiten, Anmeldung, Sitzungen,<br/>Urlaub, Budgets"] --> storage
  service --> security
  service --> model
  storage["storage<br/>Vault, SQLite/Dateien"] --> security
  storage --> model
  security["security<br/>AES-GCM, PBKDF2,<br/>Turnstile, IP"] --> model
  model["model<br/>unveränderliche Records"]
  i18n["i18n<br/>4 Sprachen"]
  ui --> model
```

## 2. Datenmodell (`model`)

Unveränderliche `record`s: Eine Änderung erzeugt ein neues Objekt (`withType`, `withPassword` …).

```mermaid
classDiagram
  direction LR
  class User {
    <<record>>
    +String id
    +String email
    +String name
    +Role role
    +String passwordHash
    +boolean active
    +int failedLogins
    +Instant lockedUntil
    +…
    +isAdmin() boolean
    +displayName() String
    +initials() String
    +withPassword() User
    +withFailures() User
  }
  class Role {
    <<enumeration>>
    ADMIN
    EMPLOYEE
  }
  class WorkDay {
    <<record>>
    +LocalDate date
    +DayType type
    +List entries
    +String note
    +empty() WorkDay
    +isBlank() boolean
    +worked() Duration
    +pauses() Duration
    +begin() Optional
  }
  class TimeEntry {
    <<record>>
    +LocalTime start
    +LocalTime end
    +Duration pause
    +String project
    +String activity
    +EntrySource source
    +withPause() TimeEntry
    +asManual() TimeEntry
    +span() Duration
    +net() Duration
    +overnight() boolean
  }
  class DayType {
    <<enumeration>>
    WORK
    HOME_OFFICE
    BUSINESS_TRIP
    VACATION
    SICK
    FLEX_DAY
    VACATION_PENDING
  }
  class EntrySource {
    <<enumeration>>
    CLOCK
    MANUAL
  }
  class Contract {
    <<record>>
    +Duration weeklyTarget
    +Set workDays
    +int vacationDays
    +FederalState state
    +standard() Contract
    +dailyTarget() Duration
  }
  class FederalState {
    <<enumeration>>
    BW
    BY
    BE
    BB
    HB
    HH
    HE
    MV
  }
  class ClockState {
    <<record>>
    +LocalDateTime start
    +LocalDateTime pausedSince
    +Duration paused
    +String project
    +String activity
    +boolean autoPaused
    +startingAt() ClockState
    +isPaused() boolean
    +pauseAt() Duration
    +netAt() Duration
    +pause() ClockState
  }
  class Structure {
    <<record>>
    +List groups
    +List projects
    +Set memberships
    +Set assignments
    +empty() Structure
    +newId() String
    +group() Optional
    +project() Optional
    +childrenOf() List
  }
  class OrgSettings {
    <<record>>
    +String company
    +int idleMinutes
    +boolean autoBreak
    +boolean autoStop
    +Duration dailyLimit
    +DeliverySettings delivery
    +SecuritySettings security
    +defaults() OrgSettings
    +withDelivery() OrgSettings
    +withSecurity() OrgSettings
  }
  class SecuritySettings {
    <<record>>
    +boolean selfRegistration
    +int rememberDays
    +boolean bindToIp
    +boolean publicIpLookup
    +boolean captchaEnabled
    +String captchaSiteKey
    +String captchaSecret
    +int historyDays
    +…
    +defaults() SecuritySettings
    +rememberEnabled() boolean
    +captchaActive() boolean
  }
  class DeliverySettings {
    <<record>>
    +Mode mode
    +String smtpHost
    +int smtpPort
    +Security security
    +String smtpUser
    +String smtpPassword
    +String sender
    +String recipients
    +…
    +disabled() DeliverySettings
    +recipientList() List
  }
  class SessionRecord {
    <<record>>
    +String id
    +String userId
    +String email
    +Method method
    +Instant started
    +Instant lastSeen
    +Instant expires
    +Instant ended
    +…
    +remembered() boolean
    +isOpen() boolean
    +status() Status
    +length() Duration
    +seen() SessionRecord
  }
  class LeaveDecision {
    <<record>>
    +String id
    +String userId
    +LocalDate from
    +LocalDate to
    +int days
    +boolean approved
    +String comment
    +String decidedBy
    +…
    +markSeen() LeaveDecision
  }
  class AuditEvent {
    <<record>>
    +Instant at
    +String actor
    +AuditAction action
    +LocalDate date
    +String detail
    +String hash
  }
  class AuditAction {
    <<enumeration>>
    ENTRY_ADDED
    ENTRY_CHANGED
    ENTRY_REMOVED
    TYPE_CHANGED
    NOTE_CHANGED
    CLOCK_IN
    CLOCK_PAUSE
    CLOCK_RESUME
  }
  class MonthStatus {
    <<enumeration>>
    OPEN
    SUBMITTED
    APPROVED
  }
  class Preferences {
    <<record>>
    +boolean overtimeWarnings
    +boolean notifications
    +defaults() Preferences
  }
  class Summary {
    <<record>>
    +Duration target
    +Duration worked
    +int vacationDays
    +int sickDays
    +balance() Duration
  }
  class Text {
    +plain() String
    +multiline() String
    +html() String
  }
  class Durations {
    +format() String
    +signed() String
    +clock() String
    +decimal() String
  }
  User *-- Role
  WorkDay *-- DayType
  WorkDay *-- TimeEntry
  TimeEntry *-- EntrySource
  Contract *-- FederalState
  OrgSettings *-- DeliverySettings
  OrgSettings *-- SecuritySettings
  AuditEvent *-- AuditAction
```

## 3. Services, Speicher, Sicherheit

`Timesheet` ist das Herzstück des Programms (Tage, Rückgängig-Funktion, Sperrung von Monaten, Protokoll). `TimeClock` steuert die Stempeluhr auf dessen Basis. Alles wird über den `Vault` gespeichert (Verschlüsselung AES-256-GCM), und der `Vault` schreibt die Bytes in den `BlobStore`: `SqliteBlobStore` (Datenbank) oder `FileBlobStore` (Dateien).

```mermaid
classDiagram
  direction LR
  class Timesheet {
    +snapshot() AccountData
    +addListener() void
    +removeListener() void
    +clock() Clock
    +vacationNeedsApproval() void
    +dailyLimit() void
    +projectChoices() void
  }
  class TimeClock {
    +addListener() void
    +removeListener() void
    +status() Status
    +state() Optional
    +canClockIn() boolean
    +clockIn() void
    +pause() void
  }
  class WorkTimeRules {
    +requiredBreakMinutes() long
    +breakMinutes() long
    +hasOverlap() boolean
    +check() List
  }
  class HolidayCalendar {
    +state() FederalState
    +nameOf() Optional
    +isHoliday() boolean
    +year() Map
  }
  class AuthService {
    +listener() void
    +users() List
    +hasUsers() boolean
    +find() Optional
    +normalize() String
    +isValidEmail() boolean
    +register() User
  }
  class SessionService {
    +startup() void
    +deviceId() String
    +currentId() String
    +current() Optional
    +hasRemembered() boolean
    +restore() Restore
    +open() SessionRecord
  }
  class LeaveService {
    +pending() List
    +approve() LeaveDecision
    +reject() LeaveDecision
    +unseen() List
    +markSeen() void
    +history() List
  }
  class ProjectBudgets {
    +compute() Report
    +byUrgency() List
    +money() String
    +parseMoney() long
  }
  class AuditLog {
    +events() List
    +head() String
    +append() AuditEvent
    +firstBroken() int
    +isIntact() boolean
  }
  class Repository {
    +vault() Vault
    +loadUsers() List
    +saveUsers() void
    +loadOrg() Optional
    +saveOrg() void
    +loadAccount() AccountData
    +saveAccount() void
  }
  class StructureStore {
    +load() Structure
    +save() void
  }
  class SessionStore {
    +load() List
    +save() void
    +device() Optional
  }
  class LeaveStore {
    +load() List
    +save() void
  }
  class Vault {
    +store() BlobStore
    +read() Optional
    +write() void
  }
  class BlobStore {
    <<interface>>
  }
  class FileBlobStore {
    +current() Optional
    +previous() Optional
    +put() void
    +quarantine() void
    +describe() String
    +kind() String
  }
  class SqliteBlobStore {
    +open() SqliteBlobStore
    +driverAvailable() boolean
    +current() Optional
    +previous() Optional
    +put() void
    +quarantine() void
    +size() int
  }
  class Storage {
    +open() BlobStore
  }
  class Crypto {
    +encrypt() byte[]
    +decrypt() byte[]
    +token() String
    +sha256() String
    +hmac() String
    +sameHex() boolean
  }
  class MasterKey {
    +loadOrCreate() byte[]
  }
  class PasswordHasher {
    +hash() String
    +verify() boolean
    +needsRehash() boolean
    +wipe() void
  }
  class PasswordPolicy {
    +violation() String
    +strength() int
  }
  class Turnstile {
    +start() Challenge
    +isTestSecret() boolean
  }
  class DeviceInfo {
    <<record>>
    +String host
    +String os
    +List localIps
    +String publicIp
    +detect() DeviceInfo
    +localIpText() String
    +describeIps() String
    +sameNetwork() boolean
    +mergedLocalIps() String
  }
  class AccountData {
    <<record>>
    +Contract contract
    +Preferences preferences
    +List days
    +Map months
    +List audit
    +ClockState clock
    +fresh() AccountData
  }
  class `AuthService.Listener` {
    <<interface>>
    +passwordChanged()
    +deactivated()
  }
  `AuthService.Listener` <|.. SessionService
  AuthService o-- `AuthService.Listener`
  BlobStore <|.. FileBlobStore
  BlobStore <|.. SqliteBlobStore
  Timesheet *-- AuditLog
  Timesheet *-- HolidayCalendar
  TimeClock *-- Timesheet
  AuthService *-- PasswordHasher
  AuthService *-- Repository
  SessionService *-- Crypto
  SessionService *-- SessionStore
  LeaveService *-- LeaveStore
  LeaveService *-- Repository
  Repository *-- Vault
  StructureStore *-- Vault
  SessionStore *-- Vault
  LeaveStore *-- Vault
  Vault *-- BlobStore
  Vault *-- Crypto
  Timesheet ..> AccountData
  Timesheet ..> WorkTimeRules
  TimeClock ..> WorkTimeRules
  AuthService ..> PasswordPolicy
  AuthService ..> Turnstile
  SessionService ..> AuthService
  SessionService ..> DeviceInfo
  LeaveService ..> Timesheet
  ProjectBudgets ..> AccountData
  AuditLog ..> Crypto
  Repository ..> AccountData
  Vault ..> FileBlobStore
  Storage ..> BlobStore
  Storage ..> FileBlobStore
  Storage ..> SqliteBlobStore
```

## 4. Benutzeroberfläche (`ui`)

`Main` → `App` (Anmeldung/Abmeldung/Neustart) → `LoginWindow` oder `MainWindow`. `AppContext` hält die gemeinsamen Services, `Session` die Daten der angemeldeten Person. Die Seiten erben von `Page`.

```mermaid
classDiagram
  direction LR
  class App {
  }
  class Main {
  }
  class AppContext {
  }
  class Session {
  }
  class LoginWindow {
  }
  class MainWindow {
  }
  class LockScreen {
  }
  class NavigationRail {
  }
  class CommandPalette {
  }
  class Page {
  }
  class TimesheetPage {
  }
  class ProjectsPage {
  }
  class LeavePage {
  }
  class SessionsPage {
  }
  class TeamPage {
  }
  class StructurePage {
  }
  class AuditPage {
  }
  class SettingsDialog {
  }
  class AccountSaver {
  }
  class TrayBridge {
  }
  class IdleMonitor {
  }
  class CaptchaBox {
  }
  Page <|-- TimesheetPage
  Page <|-- ProjectsPage
  Page <|-- LeavePage
  Page <|-- SessionsPage
  Page <|-- TeamPage
  Page <|-- StructurePage
  Page <|-- AuditPage
  App *-- AppContext
  App *-- LoginWindow
  App *-- MainWindow
  App *-- Session
  Session *-- AccountSaver
  Session *-- AppContext
  LoginWindow *-- AppContext
  MainWindow *-- AccountSaver
  MainWindow *-- AuditPage
  MainWindow *-- IdleMonitor
  MainWindow *-- LeavePage
  MainWindow *-- LockScreen
  MainWindow *-- NavigationRail
  MainWindow *-- Page
  MainWindow *-- ProjectsPage
  MainWindow *-- Session
  MainWindow *-- SessionsPage
  MainWindow *-- StructurePage
  MainWindow *-- TeamPage
  MainWindow *-- TimesheetPage
  MainWindow *-- TrayBridge
  LockScreen *-- Session
  TimesheetPage *-- AppContext
  ProjectsPage *-- AppContext
  LeavePage *-- AppContext
  SessionsPage *-- AppContext
  TeamPage *-- AppContext
  StructurePage *-- AppContext
  AuditPage *-- AppContext
  SettingsDialog *-- AppContext
  SettingsDialog *-- NavigationRail
  SettingsDialog *-- Session
  TrayBridge *-- Session
  Main ..> App
  Main ..> AppContext
  LoginWindow ..> CaptchaBox
  MainWindow ..> CommandPalette
  MainWindow ..> SettingsDialog
```

## Szenario: Urlaubsantrag

```mermaid
sequenceDiagram
  actor M as Mitarbeiter
  participant TP as TimesheetPage
  participant TS as Timesheet
  participant R as Repository
  actor A as Administrator
  participant LP as LeavePage
  participant LS as LeaveService
  M->>TP: markiert Tage → „Urlaub“
  TP->>TS: putAll(VACATION)
  TS-->>TP: gespeichert als VACATION_PENDING (grau)
  TP->>R: AccountSaver speichert
  A->>LP: „Urlaubsanträge“ (Zähler im Menü)
  LP->>LS: pending()
  LS->>R: loadAccount(alle)
  A->>LP: „Genehmigen“ / „Ablehnen“ + Begründung
  LP->>LS: approve() / reject()
  LS->>TS: putAll(VACATION oder WORK + Notiz) – mit Eintrag im Protokoll
  LS->>R: saveAccount + leave.dat
  M->>TP: nächste Anmeldung → Benachrichtigung über die Entscheidung
```
