# Architecture

How Zeus Vault fits together. Paths are under `app/src/main/kotlin/com/zeusvault/` unless they say
otherwise. For a file-by-file list see [CODEMAP.md](CODEMAP.md); for step-by-step changes see
[RECIPES.md](RECIPES.md).

## 1. The big picture

```
 ┌─────────────────────────── UI (Jetpack Compose) ───────────────────────────┐
 │ MainActivity → Root: Splash/Intro → Onboarding → Lock → Permissions → MainNav │
 │ ui/screens/*   ui/components/* (Clay design system)   ui/theme/* (colours,  │
 │ motion, Lite mode)    CompositionLocals: LocalApp, LocalSession, LocalNav   │
 └───────────────▲──────────────────────────────▲──────────────────────────────┘
                 │ Flows (Room)                  │ suspend calls
 ┌───────────────┴─────────── Session (one unlocked vault) ────────────────────┐
 │ records: RecordsRepo  expenses: ExpensesRepo  reminders  planning  lists     │
 │ files: FileStore (encrypted attachments)   db: VaultDatabase (SQLCipher)     │
 └───────────────▲─────────────────────────────────────────────────────────────┘
                 │ created on unlock, dropped on lock
 ┌───────────────┴──────────── AppContainer (process-wide) ────────────────────┐
 │ keys: VaultKeys (PIN / fingerprint / recovery words → vault key)             │
 │ settings: DeviceSettings (DataStore, nothing private)  autoLock: AutoLock    │
 │ ambient: AmbientStore (locked-time cache for widgets/alarms)  inbox: Inbox   │
 │ scope (app-lifetime coroutines)                                              │
 └──────────────────────────────────────────────────────────────────────────────┘
   Pure logic, unit-tested on the PC: core/schema (Schema, Fmt, Validators, Mediclaim),
   core/domain (DueEngine, SpendStory, Insights, PaymentMatcher), core/sms (SmsParser, Merchants),
   core/importer (DocumentReader, MediclaimReader), core/crypto primitives, update/Updater.parse.
   Android edges: sms/ (SMS receiver, importer, notification listener), reminders/ (alarms, boot,
   workers), widgets/ (Glance), autofill/, scan/ (CameraX + ML Kit), update/ (GitHub updates).
```

`ZeusApp` (the Application) creates one `AppContainer`, notification channels, the auto-lock observer,
the screen-off receiver and the daily update check. Everything else hangs off the container.

## 2. Data

### Records: one table, a schema in code

Almost everything a person keeps (bank accounts, cards, policies, Mediclaim, family members, logins,
property…) is a **record**: one row in `records` (`core/data/Entities.kt`, `RecordEntity`) with typed
columns every record has (type id, category, title, belongs-to, last checked, next review, notes,
tags, ref code, timestamps) and a **JSON field bag** for that type's fields.

The record types live in code: `core/schema/Schema.kt` → `Registry.types`, a list of `RecordType`:

- `id` (stable, stored), `category` (one of 10 booklet sections, `Category`), `title`, `section`
  (grouping inside the category), `code` (ref-code prefix like `BANK 01`), `titleKeys` (fields that
  make the title), `subtitle` (a function of the fields), `brandKey` (field naming a brand → logo).
- `fields`: built with a small DSL (`text`, `long`, `money`, `date`, `choice`, `person`, `people`,
  `brand`, `link`, `phone`, `url`, `secret`, `number`…), each with `required`, `more` (under "More
  details"), `p` (private: masked), `check` (validator).
- `dues`: `DueRule`s that turn the record into due dates (premiums, EMIs, renewals, expiry…).
- `nomineeKey`, `holderKey`, `asset`/`liability`/`valueKeys` feed the nominee check and net worth.

Because fields are a JSON bag, **adding a record type or a field needs no database migration**.
Generic screens show any type: `CategoryScreen`, `AddPicker`, `RecordDetail` and `RecordEdit` in
`ui/screens/VaultScreens.kt` render whatever the schema says.

`VaultRecord` (`core/domain/Model.kt`) is the decoded record the UI and logic use (`r["key"]`,
`r.money(key)`, `r.date(key)`). People fields hold a typed name or a link `rec:<id>` to a person
record; `People.display` resolves them.

### Secret fields

Fields marked `secret` (passwords, full card numbers, PINs) are not in the JSON bag. They go to the
`secrets` table encrypted a second time with hybrid encryption (Tink HPKE, `core/crypto/TinkCrypto.kt`):
saving needs only the public key, reading one back needs a fresh fingerprint or PIN (`LocalAuth`).
Secrets are never indexed for search.

### Other tables

`expenses`, `payee_rules`, `budgets`, `reminder_state`, `custom_reminders`, `change_log`, `wish_items`,
`shop_items`, `cash_flow`, `annual_review`, `net_worth`, `kv`, `search_index`, `attachments`.
DAOs: `core/data/Daos.kt`; repositories: `core/data/RecordsRepo.kt`, `core/data/Repos.kt`.
Room database `VaultDatabase` is **version 1, no migrations yet**: any entity change needs a
`Migration` (see RECIPES §9).

### Files

Photos, scans and PDFs: `FileStore` (`core/data/FileStore.kt`), each file AES-256-GCM
stream-encrypted under a random name in `filesDir/att_<slot>`, never in the gallery. The
`attachments` table links them to records.

### Device settings

`core/session/DeviceSettings.kt` (`Settings` data class, DataStore). Only non-private choices:
appearance (theme, palette, Lite mode, haptics), auto-lock, reminder time, SMS on/off, widget and
notification choices, update checks, one-time prompts. Settings travel inside backups
(`core/backup/SettingsBackup.kt` lists which ones and why some don't).

## 3. Security model

- **Keys** (`core/crypto/VaultKeys.kt`): one random 256-bit vault key per slot (main and decoy),
  stored only wrapped: by the PIN (Argon2id 64 MB × 3, peppered with a hardware Keystore secret,
  `HardwareKeys.kt`), by a biometric-bound Keystore key, and by the 24-word recovery phrase
  (`RecoveryPhrase.kt`). Wrong PINs back off (`PinPolicy.kt` → `AttemptLimiter`).
- **Database**: SQLCipher keyed with the vault key, open only while unlocked.
- **Locking** (`core/session/AutoLock.kt`): after the chosen idle time, when the app leaves the
  screen, and at once on screen off. Hand-offs to other apps (camera, file picker, settings, payment
  apps) set `autoLock.suspended = true` for one trip out, at most 10 minutes. Screen off still
  locks after the first minute of a hand-off. Returning clears expired clipboard copies.
- **Restore** (`core/backup/BackupOps.kt`): check the sealed field key and database integrity,
  stage attachments, then close the vault. Move the database, attachments and key file aside
  during replacement. On failure, undo the moves in reverse order. A leftover recovery copy
  blocks replacement of its corresponding file or directory.
- **While locked**: widgets, alarms and the lock screen read `AmbientStore` (a small cache under its
  own Keystore key, no account numbers). Things that happen while locked (a bank SMS, "Mark paid" on
  a notice) are sealed into the `Inbox` with the vault's public key and applied at the next unlock.
- **Screens**: FLAG_SECURE everywhere; keyboards are asked not to learn; deep links into the app carry
  a per-install secret (`core/session/RouteGate.kt`).
- **Network**: only `update/Updater.kt`, HTTPS to GitHub hosts, system CAs only
  (`res/xml/network_security_config.xml`). ML Kit's telemetry backend is removed in the manifest.
- **Backups** (`core/backup/`): `.uvault` = database + attachments + settings, zipped, sealed with
  AES-256-GCM under a key from the recovery words or a backup password (Argon2id). The readable header
  holds only counts and the date.

## 4. UI

### Navigation

`MainActivity.Root` decides the top level: splash/intro (`ui/screens/Splash.kt`) → onboarding
(`Gateway.kt`) → lock screen (`Gateway.kt`) → first-run permissions (`Permissions.kt`) → `MainNav`.
`ui/MainNav.kt` is the single NavHost: five tabs (home, vault, expenses, search, me) and every other
route (`record/{id}`, `edit/{type}/{id}?prefill=…`, `mediclaim`, `update`, `settings/…`).
Routes coming from notifications and widgets go through `app.pendingRoute`.

### Design system ("Clay")

- `ui/theme/Theme.kt`: `ZeusTheme` picks light/dark (by time of day, system or fixed) and a palette
  (`Palettes.kt`), provides `Clay.colors` (`Color.kt`), haptics, and `LocalMotion`
  (`animate` off in Lite mode or with Android's Remove animations; `lite` flattens surfaces).
- `ui/theme/Liquid.kt`, `ui/theme/Glass.kt`: the Glass style. `Modifier.screenBackground()` paints the
  scene behind each screen; `Modifier.clay()` turns into liquid glass (each card redraws the scene
  behind it, frosted and bent at the edges by a RuntimeShader); the tab bar blurs the live screen
  through `liveBlurBehind`. `ClayColors.glass` switches it, from `AppearanceSettings.glass`.
- `ui/theme/Styles.kt`: the other card styles (`SurfaceStyle`: Neumorphism, Aurora, Minimal, Bento Expressive, Wallet), picked in
  Appearance and stored as `AppearanceSettings.style`; `ClayColors.style` routes `clay()`/`clayInset()`.
- `ui/theme/ClayModifier.kt`: `Modifier.clay()` (soft shadowed surface; flat in Lite mode),
  `clayInset()` (input boxes, tracks), `clayPress()` (press bounce + haptic).
- `ui/components/Clay.kt`: `ClayCard`, `ClayButton`, `Pill`, `ChipRow`, `RecordRow`, `SectionHeader`,
  `EmptyState`, `BrandTile` (logo or initials), `CardFace`, `Ring`, `Donut`, `TrendLine`, `BarChart`,
  `ProgressTrack`, `AnimatedMoney`, `drawIn()` (chart draw-in), `Modifier.appear()` (staggered entrance).
- `ui/components/Inputs.kt`: `ClayField` (text input with inline error), `DateField` (DD-MM-YYYY with
  automatic dashes + calendar), `SwitchRow`, `RadioRow`, `ProgressCard`, dialogs.
- `ui/components/Scaffold.kt`: `Screen(title, subtitle, onBack, actions, dirty, onRefresh) { items }`
  is the standard page: header, a LazyColumn tagged `screen_list`, discard-changes guard, pull to refresh.
- `ui/components/ZIcons.kt`: the app's stroke icons as path data.
- Brand logos: `BrandTile(nameOrKey)` → `core/brand/BrandArt.kt` → `res/drawable*/brand_<key>`.

### Formatting

`core/schema/Fmt.kt`: `money` (₹ with Indian grouping), `compact` (₹1.13 Cr, ₹14.6 L), `full`/`dayMonth`
dates, `dateInput`/`dateShown` for typing, `expiryInput` for MM/YY, `amountInput`/`editable` for amounts.

## 5. Features and where they live

| Feature | Logic | UI |
|---|---|---|
| Vault sections and records | `core/schema/Schema.kt`, `core/data/RecordsRepo.kt` | `ui/screens/VaultScreens.kt` |
| Due dates and reminders | `core/domain/DueEngine.kt` (+ `NoticePlanner`), `reminders/Reminders.kt` | `ui/screens/RemindersScreens.kt`, Home |
| Expenses from SMS | `core/sms/SmsParser.kt`, `core/sms/Merchants.kt`, `sms/SmsReceivers.kt`, `core/data/Repos.kt` (ExpensesRepo) | `ui/screens/ExpensesScreens.kt`, `ExpenseVisuals.kt` |
| Expenses page numbers | `core/domain/SpendStory.kt` | `ui/screens/ExpenseVisuals.kt` |
| Budgets, subscriptions, net worth, nominee check, money lent | `core/domain/Insights.kt` | Expenses, Planning, Lists screens |
| Mediclaim | `core/schema/Mediclaim.kt`, types `health_insurance` and `health_claim` in Schema.kt, `core/importer/MediclaimReader.kt` | `ui/screens/MediclaimScreen.kt` |
| Add from a file (PDF, image, Word, shared text) | `core/importer/SmartImport.kt` (text extraction + save), `DocumentReader.kt` | `ui/screens/ImportScreen.kt` |
| Scanner (camera, OCR, CVV cover) | `scan/ScanScreens.kt`, `scan/ImageOps.kt` | same |
| Document vault (two-sided scans, smart filing, masked sharing) | `core/smart/SmartFiling.kt`, `scan/ShareDoc.kt`, `scan/OcrEngine.kt` | `scan/ScanScreens.kt` (viewer), `VaultScreens.kt` (Documents) |
| On-phone smart model (classifier that learns from corrections, typo-tolerant search) | `core/smart/Smart.kt` (stored in the vault's `kv` table) | Search, scanner |
| Education timeline | `core/schema/Schema.kt` (`certificate`, `Education`) | `ui/screens/EducationScreens.kt` |
| Expenses by account, card bill settlement | `core/domain/MoneyFlow.kt` (`ExpensesRepo.settleCardBills`) | `ui/screens/ExpensesScreens.kt` |
| Scan type picker and course reading | `core/smart/DocCatalog.kt` | `scan/ScanScreens.kt` (`DocTypePicker`) |
| Vault sections shown or hidden | `VaultOrder` in `ui/screens/VaultScreens.kt` (`vault_hidden` in `kv`) | Vault |
| Family profiles and the Home switcher | `ui/screens/ProfileScreens.kt` (`Profiles`, active profile in `kv`) | Home, `profile/{id}` |
| Passwords and autofill | `core/crypto/Passwords.kt`, `autofill/` | `ui/screens/PasswordScreens.kt` |
| Reports (locked PDFs) | `core/reports/` | `ui/screens/MeScreens.kt` (Reports) |
| Backup and restore | `core/backup/` | `ui/screens/MeScreens.kt`, `Gateway.kt` (restore) |
| Widgets | `widgets/Widgets.kt` (Glance, reads AmbientStore) | home screen |
| Updates | `update/Updater.kt`, `update/UpdateWorker.kt` | `ui/screens/UpdateScreen.kt`, Home card |
| Intro, onboarding, lock, permissions | `core/session/AppContainer.kt` | `Splash.kt`, `Gateway.kt`, `Permissions.kt` |

## 6. Background work

- **SMS**: `SmsReceiver` gets new messages; `SmsIntake` parses (OTP-like texts skipped, raw text never
  stored) and saves, or seals into the Inbox when locked. `SmsImporter` reads the last N days on demand.
- **Reminders**: `ReminderScheduler` sets exact morning/evening alarms; `ReminderAlarmReceiver` posts
  notices from AmbientStore via `NoticePlanner`; actions (Mark paid, Snooze) via `ReminderActionReceiver`;
  `BootReceiver` and `RebuildWorker` restore alarms. `ReliableReminders` opens the system battery
  optimisation list. The app reads the exemption from PowerManager and requests no direct exemption permission.
- **Updates**: `UpdateWorker` (WorkManager, daily, needs network).
- **Widgets** refresh when the vault changes (`AppContainer.onVaultChanged`) and on unlock/lock.

## 7. Tests

| Kind | Where | Runs on | What |
|---|---|---|---|
| Unit | `app/src/test` | PC (Robolectric) | schema, formats, dates, SMS parsing, readers, due engine, spend story, crypto, backups, updater parsing, date field UI |
| Screenshots | `app/src/test/.../ui/ScreenshotTest.kt`, `IntroScreenshotTest.kt` | PC, with `-Pscreenshots` | renders every route in light/dark, other palettes, Lite mode, large text |
| Device | `app/src/androidTest` | a real phone | keystore and fingerprint binding, Argon2 timing, SQLCipher, SMS while locked, ML Kit, autofill, lifecycle (rotation, back, process death), camera permission, screen walk, backup → wipe → restore |
| Shared data | `app/src/sharedTest/.../SampleFamily.kt` | both | the sample family used by screenshots and the screen walk; add new routes to `SampleFamily.routes` |

Details and commands: [TESTING_AND_RELEASE.md](TESTING_AND_RELEASE.md).

## 8. Build

Gradle (Kotlin DSL, version catalog `gradle/libs.versions.toml`): AGP 9.5, Kotlin 2.4, Compose BOM,
Room + SQLCipher, Tink, BouncyCastle, Glance, CameraX, ML Kit text recognition, PdfBox-Android,
WorkManager, DataStore. Build types: `debug`, `staging` (release-like R8 build signed for tests) and
`release` (R8, resource shrinking, arm64-v8a only, signed from `keystore.properties`). Keep rules:
`app/proguard-rules.pro`. Logos are kept by `res/raw/keep_brand_logos.xml`.

PDFBox brings in Bouncy Castle PKIX. The updater uses Android's default HTTPS trust checks.
The unused EST client includes a trust manager with an empty server check. Debug lint scans
the full dependency. Staging and release builds use R8 `-checkdiscard` to fail if EST survives
shrinking. Keep PDFBox CMS support and the vault's Argon2 provider available.

## 9. Repositories

- `solerunner26/ZeusVault` (private): the code, docs and every release with its APK.
- `solerunner26/ZeusVault-releases` (public): only signed APKs, one GitHub release per version.
  Installed apps read its latest release to update. Publish every release there too.
