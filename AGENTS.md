# AGENTS.md: start here

Guide for AI coding tools (Claude Code, Codex, Cursor, Copilot, Gemini and others) working on Zeus Vault.
Read this file first, then only the documents the task needs. Don't read the whole codebase: use the
routing table below and [docs/CODEMAP.md](docs/CODEMAP.md) to open the few files that matter.

## What this is

Zeus Vault is a private Android app (Kotlin, Jetpack Compose) for one family: an encrypted vault of
bank, insurance, Mediclaim, investment, property, family and document records, plus a password manager,
expenses read from bank SMS, reminders for every due date, budgets, widgets, backups and PDF reports.
Everything is stored encrypted on the phone. There is no server and no account. The only network use is
checking a public GitHub repo for app updates.

Owner: one person and close family; the signed APK is sideloaded (no Play Store). Target phones are
Android 14+ arm64 (minSdk 28, targetSdk 37). The UI language is plain Indian English; money is INR with
Indian digit grouping; dates are typed and shown day first (DD-MM-YYYY).

## Documents

| Need | Read |
|---|---|
| How the app is built: layers, data, security, navigation, UI system | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) |
| Where a file is and what it does (one line per file, generated) | [docs/CODEMAP.md](docs/CODEMAP.md) |
| Step-by-step: add a record type, screen, setting, due rule, reader, logo, test | [docs/RECIPES.md](docs/RECIPES.md) |
| Build, test on the PC and the phone, release, publish updates | [docs/TESTING_AND_RELEASE.md](docs/TESTING_AND_RELEASE.md) |
| What changed in each version | [CHANGELOG.md](CHANGELOG.md) |

## Routing: the task, and the files to open

| Task | Open first |
|---|---|
| New kind of record (a form in the vault) | `core/schema/Schema.kt` (Registry.types), then RECIPES §1 |
| A field, label, choice list or validation | `core/schema/Schema.kt`, `core/schema/Validators.kt` |
| Due dates, reminders, notices | `core/domain/DueEngine.kt`, `reminders/Reminders.kt`, `core/session/Notifier.kt` |
| Expenses, SMS parsing, budgets | `sms/SmsReceivers.kt`, `core/sms/SmsParser.kt`, `core/data/Repos.kt`, `core/domain/SpendStory.kt`, `ui/screens/ExpensesScreens.kt` |
| Reading PDFs, photos, Word files | `core/importer/SmartImport.kt`, `core/importer/DocumentReader.kt`, `core/importer/MediclaimReader.kt` |
| A screen's look or behaviour | `ui/MainNav.kt` (routes), the screen in `ui/screens/`, components in `ui/components/` |
| Colours, dark mode, Lite mode, motion | `ui/theme/` (Theme.kt has `LocalMotion`; ClayModifier.kt draws surfaces) |
| Encryption, PIN, fingerprint, lock | `core/crypto/`, `core/session/AppContainer.kt`, `core/session/AutoLock.kt` |
| Backup and restore | `core/backup/` |
| Updates from GitHub | `update/Updater.kt`, `update/UpdateWorker.kt`, `ui/screens/UpdateScreen.kt` |
| Brand logos | `core/brand/Brands.kt`, `core/brand/BrandArt.kt`, `tools/fetch_logos.py` |
| Widgets | `widgets/Widgets.kt` |

All app paths are under `app/src/main/kotlin/com/zeusvault/`.

## Rules that matter (breaking these loses people's data or their trust)

1. **Never lose data.** The database schema is Room version 1 with no migrations. Changing an `@Entity`
   (adding, renaming or removing a column or table) needs a version bump and a `Migration`, plus a test;
   otherwise existing vaults fail to open. Record fields don't need this: they live in a JSON field bag,
   so new record types and fields are schema-free (see RECIPES §1).
2. **Keep record type ids and field keys stable.** They are stored in users' vaults. Rename labels, not keys.
3. **Nothing leaves the phone.** Don't add network calls, analytics, crash reporters or SDKs that phone
   home. Internet exists only for `update/Updater.kt` (HTTPS, GitHub hosts only). Library telemetry is
   removed in `AndroidManifest.xml`; keep it removed.
4. **Secrets stay secret.** Card numbers, passwords and PINs use secret fields (encrypted twice, never
   searched, never logged, never in notifications or widgets unless the person turns amounts on). CVVs
   are never stored. Clipboard copies clear after 30 s.
5. **Signing key.** Release APKs are signed with a key kept outside the repo (`keystore.properties`,
   git-ignored). Never create a new key, never commit it: installed apps only accept updates signed with it.
6. **Dates:** type and show day first. Use `DateField` for input (digits only, dashes added for you,
   stores ISO `yyyy-MM-dd`) and `Fmt.full/dayMonth` for display. Never show `YYYY-MM-DD` to a person.
7. **Motion:** read `LocalMotion.current.animate` (or `reduceMotion()`) before animating; Lite mode and
   Android's "Remove animations" must turn every animation off.
8. **Copy style:** short, plain sentences that say what happens. No jargon, no exclamation marks.
9. **Test before you ship.** Unit tests and lint on the PC, then the device suites on the debug and the
   minified (staging) builds. See docs/TESTING_AND_RELEASE.md. Device tests erase the app's data.

## Commands (Windows, Git Bash)

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew testDebugUnitTest lintDebug                                     # unit tests + lint (PC)
./gradlew testDebugUnitTest --tests "*ScreenshotTest" -Pscreenshots --rerun # render every screen to app/build/screenshots
./gradlew connectedDebugAndroidTest                                       # device tests (erases app data)
./gradlew connectedStagingAndroidTest -PtestBuildType=staging             # device tests on the R8 build
./gradlew assembleRelease                                                 # signed release APK (needs keystore.properties)
python tools/codemap.py                                                   # refresh docs/CODEMAP.md after adding files
```

When you finish a change: update CHANGELOG.md, regenerate the code map if files were added or moved,
and update ARCHITECTURE.md or RECIPES.md if the way something works changed.
