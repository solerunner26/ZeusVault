# Zeus Vault

An offline-first Android app that turns the Family Vault booklet into a locked, searchable record of
your family, insurance, banking, loans, investments, property, contacts and succession details, with
expenses tracked from bank SMS, reminders for every due date, and a password manager.

Everything stays on the phone, encrypted. No account, no server, no analytics. The internet is used for
one thing only: checking a public GitHub repository for a newer Zeus Vault and downloading it, over HTTPS,
with nothing from the vault sent. That can be switched off in Me > Updates.

## For developers and AI tools

Start with [AGENTS.md](AGENTS.md). Architecture: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) ·
how-tos: [docs/RECIPES.md](docs/RECIPES.md) · file index: [docs/CODEMAP.md](docs/CODEMAP.md) ·
testing and releases: [docs/TESTING_AND_RELEASE.md](docs/TESTING_AND_RELEASE.md) · [CHANGELOG.md](CHANGELOG.md).

## What's inside

| Area | Highlights |
|---|---|
| **Vault** | 10 booklet sections and 50+ record types defined once in a schema registry (every booklet field, R/P/S flags, Indian ID validation: PAN, Aadhaar with Verhoeff, IFSC, MICR, PRAN, Voter ID, passport, PIN code, mobile, UPI, vehicle plates, card Luhn). Generic list, detail and add/edit screens; brand tiles for ~150 Indian banks, insurers, fund houses and services; card network detection; linked records; attachments; change log. |
| **Passwords** | Logins, PINs and secure notes; reveal and copy behind a fresh fingerprint or PIN; clipboard marked sensitive and cleared after 30 s; generator (8–64, look-alike skipping, passphrases); strength meter; password check (weak, reused, old); Android autofill matched by app package or website domain; Google/Apple CSV import. |
| **Expenses** | Bank and UPI SMS parsed on the phone (≈200 sender IDs, per-bank templates plus generic rules, OTPs dropped unread, duplicates merged); 90-day import; bank-app notification listener; statement CSV import; manual entries; **cash in hand** wallet (ATM withdrawals in, cash spends out); split, recategorise and transfers; learned payee rules; budgets with 80%/100% heads-ups and pace. |
| **Reminders** | Premiums, EMIs, card bills, maturities, locker rent, renewals, subscriptions, money due back, document expiry and your own reminders; notices 7 days ahead then daily, 6 PM on the due date, one overdue notice; Mark paid / Snooze from the notice, even while locked; auto-marked paid from a matching bank SMS; Pay on CRED, the bank's app or a UPI link; month calendar. |
| **Planning** | Emergency action sheet, nominations with a **nominee check** (missing, self, minor without guardian, unknown person, stale), assets and liabilities with a **net worth trend**, monthly cash flow, annual review, change log. |
| **Extras** | **Subscriptions tracker** (true monthly cost, trials ending, unused, spotted in your SMS), **money lent tracker** (part repayments, interest, overdue), wishlist and shopping list with share-from-shopping-apps. |
| **Add from a file** | Share a screenshot (a Google Keep note, a photo of a card), a PDF or a Word (.docx) file, or a Keep note as text: it is read on the phone (on-device OCR, PDF text or page OCR, .docx unpacking) and cards, bank accounts, logins, UPI IDs and PAN/Aadhaar/passport/licence numbers are sorted into the right sections for you to review before saving. CVVs are dropped, duplicates are flagged, and you're reminded to delete the unencrypted original. |
| **Documents** | In-app camera scanner with live edge detection and auto-capture, crop and perspective fix, filters, front/back pages, CVV found and covered automatically, on-device OCR to fill fields, expiry reminders; viewer behind fresh auth. |
| **Reports and backup** | AES-256 password-locked PDFs (whole vault, a section, chosen records, expenses, wishlist, emergency sheet); encrypted `.uvault` backup locked by your recovery words or a backup password; CSV export behind a warning. |
| **Widgets** | Upcoming dues (2×2, 4×2) and Spending this month (4×2, 4×3), amounts hidden by default, optional hiding while the phone is locked. |
| **Look and feel** | Claymorphism with six colour themes (Violet & Peach, Ocean & Coral, Forest & Amber, Rose & Plum, Midnight & Gold, Graphite & Sky), each with day and night versions checked for WCAG contrast; automatic day/night by time of day; Nunito; press squish with haptics; animated amounts; staggered entrances; feature showcase splash; reorderable Vault sections; accessible labels and 48 dp touch targets throughout. |
| **Feedback** | Buttons show a spinner and ignore double taps while saving; failures show a message with Retry instead of crashing; "Discard changes?" on Back from a half-filled form (gesture and arrow); pull down on Expenses to re-check recent bank SMS; badges on Home (overdue) and Expenses (to review); a friendly explanation before Android's notification prompt; notification channels and categories; card expiry gets its slash as you type (1131 → 11/31); layouts grow with large system text. Snackbars with Undo (delete, mark paid, budgets, rules, senders, custom reminders, cleared shopping items), "Paid recently" with undo for SMS auto-matches, progress cards and system notifications for SMS import and long jobs, first-use hints, inline validation on every field, confirmations before anything destructive, a 30-day backup reminder, and a first-run prompt to keep reminders reliable on strict phone brands. |

## Security design

- A random 256-bit vault key encrypts the database (SQLCipher) and every attachment (Tink streaming AES-GCM).
- The vault key is stored only wrapped: by your PIN (Argon2id, 64 MB, 3 passes, peppered with a hardware
  Keystore secret so a copied file can't be guessed offline), by a biometric-bound Keystore key, and by your
  24-word recovery phrase.
- Secret fields (passwords, full card numbers) get a second layer: hybrid encryption (HPKE X25519 / AES-256-GCM).
  Saving needs no fresh auth; reading one back needs a fresh fingerprint or PIN.
- 5 wrong PINs → 30 s wait, doubling up to 1 hour; optional erase after 15. Auto-lock on leaving and on screen off.
- FLAG_SECURE on every screen, Android backup off, keyboard learning off, HTTPS-only networking that trusts
  only Android's own certificate authorities and talks only to GitHub for updates (no analytics or telemetry),
  notifications without account or card numbers.
- Updates install only if the APK is Zeus Vault, newer, signed with the same key, and matches GitHub's SHA-256.
  They replace the app in place; the vault and settings stay.
- Optional decoy PIN that opens a separate vault with its own key and database.
- Other apps can't deep-link into an unlocked vault: notification and widget links carry a per-install secret.
- Rotation, dark mode and font-size changes are handled in place, so nothing typed is lost and no vault
  data goes into saved-state bundles.
- ML Kit's telemetry uploader is removed at build time; BouncyCastle is pinned to a current release.

## Requirements

Android 9 or later (built and tested for Android 14–17; tested on a Pixel 10 Pro, Android 17).

## Build

Uses the Android Studio JDK and SDK (compile SDK 37).

```bash
./gradlew assembleDebug                 # debug build
./gradlew testDebugUnitTest             # unit tests (JVM + Robolectric)
./gradlew lintDebug                     # lint
./gradlew connectedDebugAndroidTest     # UI tests on a connected phone or emulator
./gradlew connectedStagingAndroidTest -PtestBuildType=staging   # UI tests on the R8-minified build
./gradlew assembleRelease               # signed release APK (arm64)
./gradlew testDebugUnitTest --tests "*ScreenshotTest" -Pscreenshots   # renders every screen, light/dark/all themes, to app/build/screenshots
```

### Release signing

Release builds are signed with a key described in `keystore.properties` at the repo root (git-ignored):

```properties
storeFile=C:/path/to/zeusvault-release.jks
storePassword=...
keyAlias=zeusvault
keyPassword=...
```

Keep the keystore and its passwords safe and backed up: updates to an installed app must be signed with
the same key.

## Install on a phone

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

Or copy the APK to the phone and open it (allow installs from that source when asked). After installing,
turn on SMS reading in **Expenses → SMS and import**, and allow notifications and exact alarms in
**Me → Notifications and widgets**.

## Project layout

```
app/src/main/kotlin/com/zeusvault/
  core/schema      record types, validators, formatting
  core/crypto      keys, Argon2id, Tink, recovery phrase, PIN policy, passwords
  core/data        Room database, repositories, encrypted file store
  core/domain      due dates, notices, net worth, nominee check, money lent, subscriptions, budgets
  core/sms         SMS parser and merchant table
  core/reports     PDF reports
  core/backup      .uvault backup and restore
  core/session     unlock session, auto-lock, notifications, widget cache, locked-time inbox
  ui               Compose screens and clay components
  reminders, sms, widgets, autofill, scan   Android entry points
```
