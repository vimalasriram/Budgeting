# Ledger — Budget & Expense Tracker

Track your expenses against your budget. An Android app that keeps everything on
your phone: no account, no sync, no network access.

Set a monthly budget per category, log expenses as they happen, and see where you
stand — a bar chart of spending against each category's budget, and an on-request
check of budget vs. actual with savings suggestions for whatever you're
overspending on.

## Features

- **Budget** — an overall monthly total plus a per-category breakdown. Categories
  are yours to add, rename, or remove.
- **Add Expense** — date, category, amount, optional note. Categories not in your
  budget can be entered ad hoc.
- **All Entries** — every expense, editable and deletable in place.
- **Chart** — spending per category for any month, with a marker showing what you
  budgeted, and bars that turn red where you've gone over.
- **Insights** — run a budget-vs-actual check or ask for savings tips. Nothing
  runs on its own.

The header always shows total budget, spent this month, and what's left.

## Your data

Everything is stored in the app's private storage on your device
(`filesDir/ledger/`), written atomically so an interrupted save can't corrupt
your history. It persists across app restarts, updates, and reboots.

The app requests **no permissions at all** — there is no `INTERNET` permission,
so nothing can leave your phone. Fonts and every other asset are bundled in the
APK.

Android's own backup (Google account backup, and phone-to-phone transfer) is
enabled for the ledger files, so your data follows you to a new device. There is
no separate export feature.

## Building

Requires JDK 17 and the Android SDK (platform 35). Android Studio will pick the
project up as-is.

```bash
./gradlew assembleDebug      # app/build/outputs/apk/debug/
./gradlew test               # unit tests
```

For a signed release build, create `keystore.properties` at the repo root — it's
git-ignored, and should stay that way:

```properties
storeFile=/absolute/path/to/ledger.jks
storePassword=…
keyAlias=ledger
keyPassword=…
```

```bash
./gradlew bundleRelease      # .aab for Google Play
./gradlew assembleRelease    # .apk for sideloading
```

Without `keystore.properties` the release build is unsigned; debug builds are
unaffected.

## Working on the interface

The entire UI and all budgeting logic live in a single file,
`app/src/main/assets/index.html`, which the app loads into a WebView. It runs in
a desktop browser too — it falls back to `localStorage` when the Android storage
bridge isn't there:

```bash
cd app/src/main/assets && python3 -m http.server 8000
```

Browser tests drive that same file:

```bash
cd tools/webtest && npm install && npm test
```

See [CLAUDE.md](CLAUDE.md) for the architecture and the rules that keep the
storage layer safe.
