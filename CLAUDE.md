# CLAUDE.md

Guidance for Claude Code (claude.ai/code) when working in this repository.

## What this is

**Ledger** — a personal monthly budget and expense tracker, packaged as an
Android app. It is single-user, fully offline, and stores everything on the
device. There is no account, no sync, and no server.

The app originated as a single-file HTML artifact (budget tracker with a
typewriter/ledger-paper aesthetic). That interface is the product, and it was
carried over to Android **verbatim** rather than rebuilt in Compose. Keeping the
UI identical was an explicit requirement.

## Architecture — read this before changing anything

The app is a native Android shell around the original web UI:

```
MainActivity (Kotlin)          ← window, insets, JS dialogs, back handling
   └── WebView                 ← served from https://appassets.androidplatform.net/
          └── assets/index.html   ← THE ENTIRE UI AND ALL BUDGET LOGIC
                 │
                 │ window.storage.get/set  (async, promise-based)
                 ▼
          LedgerBridge (@JavascriptInterface, injected as AndroidLedgerStore)
                 ▼
          LedgerStore  →  filesDir/ledger/{budget,expenses}.json
```

**All budget and expense behaviour lives in `app/src/main/assets/index.html`.**
Totals, category maths, the chart, the insights, formatting, validation — all of
it is JavaScript in that file. The Kotlin code knows nothing about budgets; it
only moves opaque strings to and from disk.

So: **a change to how budgeting works is a change to `index.html`, not to
Kotlin.** A change to how the app behaves as an Android app is Kotlin.

### Why a WebView and not Jetpack Compose

Because the requirement was that the interface and behaviour stay exactly as
they were in the HTML. A Compose rewrite would be a re-implementation with its
own rendering differences and its own bugs. If someone later wants a native
rewrite, that is a deliberate product decision, not a refactor — the WebView is
not technical debt to be paid down by default.

## Layout

```
app/src/main/
  assets/index.html          the UI + all ledger logic (see "Editing the UI")
  assets/fonts/*.woff2       bundled Google Fonts — the app never hits the network
  java/.../MainActivity.kt   WebView host: insets, JS dialogs, back, navigation lockdown
  java/.../LedgerBridge.kt   @JavascriptInterface; JSON envelopes to/from JS
  java/.../LedgerStore.kt    atomic file-backed key/value store
  res/layout/activity_main.xml   WebView between two inset scrims
  res/xml/*_rules.xml        backup rules — these are what protect user data
app/src/test/                JVM unit tests for LedgerStore
tools/webtest/               Playwright tests that drive the real index.html
```

## Data and storage

Two keys, each a JSON document the JavaScript serialises itself:

| Key        | Shape                                              |
|------------|----------------------------------------------------|
| `budget`   | `{ categories: { [name]: number }, total: number }` |
| `expenses` | `[ { id, date: "YYYY-MM-DD", category, amount, note } ]` |

Stored at `filesDir/ledger/budget.json` and `filesDir/ledger/expenses.json`.

Things that matter here:

- **Writes are atomic** (temp file → `fd.sync()` → rename). This is deliberate:
  the whole expense list is rewritten on every single add, edit, and delete, so
  a torn write would lose the user's entire history. Do not "simplify" this to a
  plain `writeText`.
- **The whole list is rewritten per mutation.** Fine at personal scale (a few
  thousand entries is well under a megabyte). If the data model ever grows
  beyond that, that is the moment to move to SQLite/Room — not before.
- **Backup rules are load-bearing.** `res/xml/backup_rules.xml` and
  `data_extraction_rules.xml` are the only thing standing between a user and
  total data loss when they change phones. If storage moves out of
  `files/ledger/`, both files must be updated in the same commit.
- Keys are restricted to `[A-Za-z0-9_-]{1,64}` because they arrive from
  JavaScript and are used as filenames.

### The bridge contract

`LedgerBridge` returns JSON envelopes rather than throwing, because exceptions
crossing the JavaScript bridge are flattened into an opaque failure:

```
get → {"ok":true,"value":"<string>"}   value is null when the key is unset
set → {"ok":true}
any → {"ok":false,"error":"<message>"}
```

The page-side shim at the top of `index.html` wraps this back into the async
`window.storage` API the ledger code was originally written against. **If you
change the envelope shape, change both sides and
`tools/webtest/bridge.test.mjs`, which encodes the contract.**

## Editing the UI

`app/src/main/assets/index.html` is the original artifact with a small,
deliberate set of changes. When editing, preserve them:

1. **Fonts are local.** The original `@import` from Google Fonts is replaced
   with `@font-face` rules pointing at `assets/fonts/`. The app has **no
   `INTERNET` permission** — a remote font URL will silently render nothing.
   Inter is the variable file (`font-weight: 100 900`); Special Elite and IBM
   Plex Mono are static weights.
2. **The `window.storage` shim** sits above the ledger script. It binds to
   `AndroidLedgerStore` when present and falls back to `localStorage`
   otherwise — that fallback is what lets you open `index.html` in a desktop
   browser to work on the UI without building the app.
3. **`todayISO()` returns the local calendar date.** The original used
   `toISOString()`, which is UTC and files an early-morning expense under the
   previous day — and at a month boundary, the previous month. Do not revert it.
4. **`window.btHandleBack()`** is called by `MainActivity` on back. It returns
   `true` when it consumed the press (closed an edit form, or returned to the
   Budget tab) and `false` to let the app exit.
5. Storage-error banners say "local storage" rather than referring to Claude
   artifacts.

Everything else is untouched artifact code, including its style. Match the
surrounding style when editing it; do not modernise or reformat it wholesale.

## Testing

```bash
./gradlew test                                  # LedgerStore unit tests (JVM, no device)
cd tools/webtest && npm install && npm test     # drives the real index.html in Chromium
./gradlew assembleDebug                         # build
```

`tools/webtest` is the only coverage of the ledger's actual behaviour, since
that behaviour is all JavaScript. **If you change `index.html`, run it.** It
checks budget entry, expense add/edit/delete, persistence across reloads, the
chart, the insights, and the back hook.

Note that `npm test` needs a Chromium that Playwright can find; on a machine
with `PLAYWRIGHT_BROWSERS_PATH` already set, it uses that.

## Build and release

- Kotlin, AGP 8.7.3, Gradle 8.11.1, JDK 17.
- `compileSdk`/`targetSdk` 35, `minSdk` 26 (adaptive launcher icons; ~99% of
  devices in service).
- Release signing reads `keystore.properties` at the repo root
  (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). It is git-ignored,
  and **must stay that way** — never commit a keystore or its passwords. Without
  that file, release builds are simply unsigned; debug builds still work.
- R8 is on for release. `proguard-rules.pro` keeps `LedgerBridge` and its
  `@JavascriptInterface` methods — **without that keep rule, R8 renames them and
  storage silently stops working in release builds while debug stays fine.**
- `noCompress += "woff2"` in `app/build.gradle.kts` — re-compressed fonts cannot
  be mapped out of the APK.

## Conventions and constraints

- **No network, ever.** There is no `INTERNET` permission and the app should
  keep it that way. `shouldInterceptRequest` answers unrecognised URLs with a
  local 404 rather than `null`, so WebView cannot even attempt a fetch, and
  `shouldOverrideUrlLoading` blocks navigation away from the bundled page.
- **No analytics, no crash reporting, no third-party SDKs.** This is one
  person's financial data on their own phone.
- Dependencies are intentionally minimal: `core-ktx`, `activity`, `webkit`.
  Adding one should clear a real bar.
- The design is light-only by intent (paper and ink). Algorithmic darkening is
  explicitly disabled; do not add a dark theme without redesigning the palette.
- Currency is formatted by `Intl`/`toLocaleString` with a hardcoded `$` prefix
  in `fmt()`. Making the currency configurable means changing `fmt()` in
  `index.html`.

## Known gaps

- No export/import. Data leaves the device only via Android's own backup.
- No recurring expenses, no multi-month budgets — a budget is a single current
  set of category amounts, and the chart compares any month against it.
- No instrumented (`androidTest`) tests; the WebView layer is covered only by
  the browser tests plus manual checks.
