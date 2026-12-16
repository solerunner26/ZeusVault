# Zeus Vault 1.2 plan

Requested by the user on 2026-12-16. Shipped in order: 1.1.2 (design review fixes) first, then 1.2.0.
Every step ends with unit tests, lint, the device suite on debug and R8 builds, and the force-stop
persistence check on the user's Pixel 10 Pro before anything is pushed or released.

## Decisions the user made
- Dates are typed and shown as DD-MM-YYYY. Typing 07091985 shows 07-09-1985 (7 September 1985).
  Dashes appear by themselves. Stored as ISO inside the vault, so old records keep working.
- Updates come from a separate public repo (ZeusVault-releases) holding only signed APKs. The code repo
  stays private. The app gains INTERNET only to ask GitHub for the latest release, daily and from a
  Settings button, and can be switched off. It sends no vault data. Updates install in place over the
  old version (data kept); the app is never uninstalled first, because that would erase the vault.

## Features
1. **Intro instead of the long splash.** Three swipeable pages on first run: the brand page (animated
   logo), then two feature pages with icons, illustrations and short text. Skip and Next on each page.
   Later launches show only a short brand moment.
2. **Updates from GitHub.** Daily background check plus "Check for updates" in Settings. Download the
   APK, check its SHA-256 and that it is signed with the same key, then install with PackageInstaller.
   Android asks once to allow Zeus Vault to install apps; later updates can install without a tap.
   Notifications for "update available", "installing" and "updated".
3. **Animations with an off switch.** Screen transitions, chart draw-in, list entrances, count-ups.
   A "Lite mode" in Appearance turns off animation and the soft clay shadows (which cost the most) for
   slower phones. It also follows Android's "Remove animations" setting.
4. **Dates.** One date field used everywhere a date is typed, with automatic dashes and a calendar
   button. Errors say what's wrong ("Month must be 01 to 12").
5. **Mediclaim.** A dedicated section: policies (insurer, policy number, plan, floater or individual,
   sum insured, top-up, members with their health card IDs, period, premium, TPA and helpline, room
   rent limit, co-pay, waiting periods, no-claim bonus, agent, nominee), claims (member, hospital,
   dates, claimed, approved, status) and documents. Add from a PDF or photo: the text is read on the
   phone and the fields are filled in for review. Renewal alerts at 30, 15, 7 and 1 days, and on the day.
6. **Logo where it belongs.** Intro, lock and setup screens, Me/About with the version, notifications,
   widgets, PDF reports, update screens, empty states where the app speaks for itself.
7. **Permissions at first run, and a new Expenses page.** After setup, one screen asks for SMS and
   notifications (and battery). With SMS allowed, reading turns on and the last 90 days are imported
   with a progress bar. Expenses is redesigned as a visual page (details in the code).
8. **Complete backups.** Settings (theme, auto-lock, reminder time, extra SMS senders, widget and
   notification choices) join the database and every file. Restore puts everything back. The backup
   screen shows what's inside before you restore.
9. **Real brand logos.** Logos for banks, cards, insurers and services bundled inside the app (no
   downloading at run time), used wherever that brand appears. Falls back to the coloured initials.

## Status
- [x] 1.1.1 released (camera crash, import review fixes)
- [x] 1.1.2 design review fixes (released 2026-12-16)
- [x] 1.2.0 features 1 to 9 built and unit-tested
- [ ] 1.2.0 device suite, release, publish to the public releases repo
