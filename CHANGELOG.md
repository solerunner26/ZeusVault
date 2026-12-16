# Changelog

Newest first. Versions match `versionName` in `app/build.gradle.kts` and the GitHub release tags.

## 1.3.0 (16 Dec 2026)
- Glass style, on by default: frosted, see-through cards over a colourful background, with edges that
  bend what is behind them like thick glass (Android 13 and later; frost only on Android 12) and a
  frosted tab bar over the scrolling screen. Me › Appearance › Glass style turns it off; Lite mode
  turns it off too. Built with Android's own blur and shader effects, no new libraries.

## 1.2.0 (16 Dec 2026)
- First launch: a three-page animated intro instead of the 13-page showcase; later launches show the
  logo for a moment. Me › See the intro again.
- Updates from GitHub: daily check and Me › Updates; verified (same key, newer, SHA-256) and installed
  in place. Internet is used for this only.
- Animations: directional screen transitions, charts that draw in. Lite mode (Appearance) turns off
  animation and soft shadows for slower phones; Android's Remove animations does too.
- Dates typed day first, DD-MM-YYYY, with dashes added automatically, in every date field, with a
  calendar picker and plain error messages.
- Mediclaim: full policy details, claims, a Mediclaim page (family cover, renewal countdown, who isn't
  covered, helplines), renewal alerts 30 and 15 days ahead then daily, and reading a policy from its
  PDF or a photo.
- Logo: on the intro, notifications, the About area; real brand logos (123) for banks, cards, insurers
  and services, bundled in the app.
- Permissions asked once after setup (SMS, notifications, background), then 90 days of bank SMS read
  with progress. Me › Permissions.
- Expenses redesigned: month chart against last month with a projection, heatmap calendar, category
  tiles, payment methods, top payees, insights.
- Backups include settings; restore shows what a backup holds first.
- Fix: auto-lock could stay off after handing off to another app (file picker, settings, payment app).

## 1.1.2 (16 Dec 2026)
- Design review: headers no longer collide with buttons, Planning headings don't repeat, amounts show
  as typed, cash-flow fields accept decimals, brand fields line up, empty progress rings are visible.

## 1.1.1 (16 Dec 2026)
- Fix: taking a photo crashed; the camera permission is asked first.
- Add from a file: logins named from their own paragraph; items already in the vault unticked.

## 1.1.0 (15 Dec 2026)
- Add from a file (screenshots, PDFs, Word files, Keep notes), card expiry slash as you type, spinners
  and retry on saves, discard prompts, more Undo, pull to refresh on Expenses, notification
  categories, rotation and font-size safety, deep-link protection, ML Kit telemetry removed.

## 1.0.0 (15 Dec 2026)
- First release: the family vault (10 sections), passwords and autofill, expenses from SMS, reminders,
  budgets, widgets, scanner, reports, encrypted backups, decoy PIN.
