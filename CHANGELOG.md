# Changelog

Newest first. Versions match `versionName` in `app/build.gradle.kts` and the GitHub release tags.

## 1.5.0-audit.1 (1 Jan 2027, phone test)
- Open Android’s battery optimisation list for reminder setup. Choose All apps, Zeus Vault, then Don’t optimise.
- Add a themed launcher icon, keep widget sizes compatible with older phones and reduce redraw work during onboarding.
- Update AndroidX Core, Activity and Fragment. Require R8 to remove the unused Bouncy Castle EST client.
- Check backups before restore and keep the original vault files until the replacement succeeds.
- Refresh reminder lead times after edits and handle SMS permission changes during import.
- Clear expired clipboard copies on return and shorten the screen-off grace period during hand-offs to one minute.
- Add loading, error and retry components and update autofill, scanning, widgets and update checks.

## 1.5.0 (17 Dec 2026)
- Mediclaim is a section of the Vault now (next to Insurance), no longer under Me.
- Show or hide any Vault section from the sections button; hidden sections keep their records and stay
  searchable. Once the vault is in use, the Vault suggests hiding sections that are still empty.
- Two new styles: Bento Expressive (Material 3 Expressive tonal tiles, no shadows) and Wallet (white
  cards on a cool page, deep navy at night) with its own Wallet Blue & Mint colours.
- Scanning starts with "What are you adding?": a searchable list of document types (Aadhaar, PAN,
  passport, licence, certificates, health, property, money) and certificates (class 10 and 12,
  diploma, B.Tech, B.Com, MBA, CA and more). The app then asks for exactly the sides it needs and files
  it under that name. Certificates also read the course and branch ("B.Tech, Computer Engineering").
  Colour and side settings are tucked under "Adjust".
- Expenses: a credit card bill paid from a bank account (CRED, net banking, BBPS) is matched to the
  card and left out, so spends are not counted twice. Bill reminders, statements, mandates, money
  requests and failed payments are no longer logged. The page has three views: Overview, Accounts
  (one card per credit card, bank account and cash, with how it was spent and the bill paid) and All
  spends (filters, 10 days at a time).
- Reports: no stamp; a letterhead with the Zeus Vault logo, a faint logo watermark on every page,
  larger and darker text, bold headings and the logo in the footer.
- Profile photos: tap the photo to take a new one or choose from the gallery.

## 1.4.0 (17 Dec 2026)
- Documents are a digital vault: scan with the camera (front and back for Aadhaar, PAN, licences, voter
  ID, RC) or pick photos or a PDF. The app reads each scan on the phone and fills what it is, whose it
  is, its number and expiry. Where the paper original is kept is now optional, under More details.
- Share a document as one image or one PDF (both sides together), with Aadhaar and other ID numbers
  covered except the last 4 digits. Rename or delete scans in the viewer.
- Education: a new section for certificates and achievements, from school to the last degree,
  sports and prizes, listed by year. Scanning one reads its year, stage and whose it is.
- Family profiles: tap your photo on Home to switch whose things you see, or swipe down on it to go
  to the next person. Each person has a profile page with their documents, education and records.
  New records belong to the open profile.
- On-phone smart helper: a small model inside the app (no internet) that recognises documents and
  certificates, learns from every correction, finds close spellings in search ("adhar" finds
  Aadhaar) and puts the results you open first. Words read from scans are searchable.
- Styles: Neumorphism, Aurora and Minimal join Clay and Liquid glass in Me › Appearance › Style,
  each with a preview. Clay is the default; a phone that had Glass on keeps it.
- Reports: new design (title band, section bands, striped rows, page footers) and an optional stamp
  with your name and mobile (removed in 1.5.0). Reports with personal details ask whether to mask numbers first;
  masked reports also cover ID numbers on included scans.
- Investments: shares (stock holdings) with symbol, quantity, buy price, value and demat account.
- Fixes: the Home tab sometimes showed another screen instead of Home; card expiry typed as 0932
  became 09/23; card statement and due days could not be saved (now a tap-to-pick day).
- Updates download over 4 parallel connections, much faster on slow networks.
- The text reader loads in the background when the app starts; a scan started earlier waits for it.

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
