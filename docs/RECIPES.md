# Recipes

Step-by-step changes, with the exact places to touch. Paths are under
`app/src/main/kotlin/com/zeusvault/` unless they say otherwise. After any recipe, run the checks in
[TESTING_AND_RELEASE.md](TESTING_AND_RELEASE.md) §1.

## 1. Add a new kind of record

Example: a "Locker key" record in Banking.

1. In `core/schema/Schema.kt`, add a `RecordType` to `Registry.types` (near its category's others):
   ```kotlin
   RecordType(
       "locker_key", Category.BANKING, "Locker key", "Lockers and UPI", "BANK",
       titleKeys = listOf("bank", "locker_no"), brandKey = "bank",
       subtitle = { m -> m["kept_at"]?.let { "Kept at $it" } ?: "" },
       dues = listOf(DueRule.OnDate("rent", "rent_due", "rent", leadDays = 15)),
       fields = fields {
           brand("bank", "Bank", r = true); text("locker_no", "Locker number", r = true)
           text("kept_at", "Where the key is kept"); date("rent_due", "Rent due"); money("rent", "Rent")
           long("notes_extra", "Notes", more = true)
       },
   ),
   ```
   - `id` and field keys are stored in people's vaults: choose them once, never rename them.
   - `section` groups records inside the category; reuse an existing section name to sit with it.
   - Field builders: `text long phone email date money number percent choice person people brand link
     url secret day repayments` (see `FieldsBuilder` in Schema.kt). `r = true` required, `more = true` under "More details",
     `p = true` masked when shown, `check = Check.X` validates (`core/schema/Validators.kt`).
2. That's it for storage: the JSON field bag needs no migration. The Add picker, category page, detail
   page and edit form all render the new type.
3. Optional: a dedicated page (see §3), search keywords (`suggestions`), net worth (`asset`/`valueKeys`).
4. Tests: add a case to `app/src/test/.../core/DomainTest.kt` if it has dues; add a sample record in
   `app/src/sharedTest/.../ui/SampleFamily.kt` so screenshots and the screen walk show it.

## 2. Add a field to an existing record type

Add one line in that type's `fields { }` block in `Schema.kt` with a **new** key. Old records simply
don't have it. Never reuse or rename an existing key; to change a label, change only the label.

## 3. Add a screen

1. Write the composable in `ui/screens/YourScreen.kt` using the standard page:
   ```kotlin
   @Composable
   fun YourScreen() {
       val s = LocalSession.current; val nav = LocalNav.current; val c = Clay.colors
       val all by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
       Screen("Title", "One-line subtitle", onBack = { nav.popBackStack() }) {
           val list = all ?: run { item { SkeletonRows() }; return@Screen }
           item { ClayCard(Modifier.fillMaxWidth()) { Text("…", color = c.text) } }
       }
   }
   ```
   `Screen` gives the header, the `screen_list` LazyColumn, pull-to-refresh and the discard guard
   (`dirty = true` on forms).
2. Add the route in `ui/MainNav.kt`: `composable("your_route") { YourScreen() }`.
3. Link to it from where people look for it (Me screen rows, a category page card, Home).
4. Add `"your_route" to "NN_name"` to `SampleFamily.routes` so it's in screenshots and the device
   screen walk (the walk expects the `screen_list` tag; a screen with its own layout needs its tag
   added in `androidTest/.../ScreenWalkTest.kt`).
5. Look at it: `./gradlew testDebugUnitTest --tests "*ScreenshotTest" -Pscreenshots --rerun`, then
   open `app/build/screenshots/NN_name_L.png` and `_D.png`.

UI rules: use `Clay.colors` (never hard-coded colours except brand/category tints), components from
`ui/components`, `Fmt` for money and dates, `DateField` for date input, `BrandTile` for brands,
`plural()` for counts, `testTag`s on things tests touch. Check `reduceMotion()` before animating.

## 4. Add a setting

1. `core/session/DeviceSettings.kt`: add the field to `Settings` (with a default), a key in `K`, read it
   in `read()`, write it in `update()`.
2. `core/backup/SettingsBackup.kt`: add it to `toJson` and `apply` if it should travel with backups
   (it should, unless it belongs to the phone: counters, one-time prompts, PIN length).
3. Show it with `SwitchRow` / `RadioRow` on the right settings screen (`ui/screens/MeScreens.kt`).
4. Test: extend `CryptoTest.backupCarriesSettingsAndSaysWhatIsInside`.

## 5. Add a due date or reminder

Add a `DueRule` to the record type's `dues` (`core/schema/Schema.kt`):
- `Periodic(label, nextKey, startKey, freqKey, amountKey, endKey, leadDays, defaultFreq)`: premiums,
  subscriptions, renewals.
- `MonthlyFromStart` (EMIs), `MonthlyDay` (card bills), `OnDate(label, dateKey, amountKey, leadDays)`
  (single dates), `MonthYear` (MM/YY expiry), `Yearly` (fixed day each year).

`DueEngine` turns rules into `DueItem`s; `NoticePlanner` decides notices (first at `leadDays`, for long
leads also at 15 days, then daily in the last week; 6 PM repeat on the day; one overdue notice).
Titles come from `DueEngine.titleFor`. Test in `DomainTest` with `DueEngine.compute(...)` and
`NoticePlanner.notices(...)`.

## 6. Teach "Add from a file" to read a new kind of document

1. Write a reader like `core/importer/MediclaimReader.kt`: `fun read(text: String): DocumentReader.Found?`
   that returns null unless it's confident (needs two or more strong cues). Fill `fields` with the
   record type's keys, `shown` with masked values for the review screen, and a `dedupeKey`.
2. Call it from `DocumentReader.read()` (next to `MediclaimReader.read(clean)`).
3. If it should spot duplicates, add a case to `ImportSaver.alreadyThere` (`core/importer/SmartImport.kt`).
4. Tests: copy `app/src/test/.../core/MediclaimTest.kt`: real-looking samples from two or three
   issuers, plus "other documents are not taken for this". Dates in documents are day first; amounts
   may be in lakhs or crores (`MediclaimReader.money`/`date` show how).

## 7. Add or fix a brand logo

1. Add the brand to `core/brand/Brands.kt` (key, name, short, colour, kind, aliases, SMS senders, UPI
   handles, Play package and website domains when known).
2. Run `python tools/fetch_logos.py` (needs Pillow). It writes `tools/logos_out/` and `report.json`
   (each match's source, app title and developer). **Check every new logo by eye**: reject product
   icons that aren't the company's symbol.
3. Copy accepted files to `app/src/main/res/drawable/brand_<key>.xml` (vectors) or
   `drawable-nodpi/brand_<key>.webp` (160×160). No code change: `BrandTile` finds them by key.

## 8. Recognise a new bank's SMS

Add its sender IDs to that brand's `senders` in `Brands.kt` (people can also add one in SMS and
import). Parsing rules are in `core/sms/SmsParser.kt`; add the message to `SmsParserTest` first.

## 9. Change a database table (rare; needs care)

Record fields don't need this (§1, §2). Only for `@Entity` classes in `core/data/Entities.kt`:
1. Change the entity, bump `version` in `core/data/VaultDatabase.kt`.
2. Write a `Migration(old, new)` with the exact SQL and add it to every `Room.databaseBuilder` call.
   Never use destructive fallback: it would erase people's vaults.
3. Test the migration on a database file from the old version, and run `BackupRestoreTest` (restoring
   an old backup goes through the same path).

## 10. Add an icon

`ui/components/ZIcons.kt`: `val Name get() = icon("name", "<SVG path data on a 24×24 grid>")`,
stroke style, round caps. Use `circle()` and `rect()` helpers for shapes.

## 11. Add a device test

`app/src/androidTest/kotlin/com/zeusvault/`. Start from `BackupRestoreTest` (logic on the real phone)
or `LifecycleTest` (driving screens). In `@Before`, wipe and set first-run flags:
`app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true, autoLockSeconds = 300) }`.
Device tests only touch Zeus Vault; never script taps with adb on a person's phone.

## 12. Release a new version

See [TESTING_AND_RELEASE.md](TESTING_AND_RELEASE.md) §3. In short: bump `versionCode` and
`versionName` in `app/build.gradle.kts`, run every test, build the signed APK, publish it to **both**
GitHub repositories, update CHANGELOG.md.
