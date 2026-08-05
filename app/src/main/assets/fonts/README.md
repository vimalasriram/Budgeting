# Bundled fonts

These are the three families the ledger UI uses, subset to Latin and bundled so
the app renders identically with no network access. They were taken from Google
Fonts; full licence texts are in `licenses/`.

| File                    | Family          | Weights | Licence      | Copyright |
|-------------------------|-----------------|---------|--------------|-----------|
| `SpecialElite-400.woff2`| Special Elite   | 400     | Apache-2.0   | © 2010 Brian J. Bonislawsky DBA Astigmatic (AOETI) |
| `Inter-Variable.woff2`  | Inter           | 100–900 | SIL OFL 1.1  | © 2016 The Inter Project Authors |
| `IBMPlexMono-500.woff2` | IBM Plex Mono   | 500     | SIL OFL 1.1  | © 2017 IBM Corp. |
| `IBMPlexMono-600.woff2` | IBM Plex Mono   | 600     | SIL OFL 1.1  | © 2017 IBM Corp. |

Inter is a single variable file covering the whole weight axis, which is why one
file serves the 400/500/600/700 the UI asks for. IBM Plex Mono is shipped as two
static weights because only 500 and 600 are used.

Both licences permit redistribution inside an application, including a paid one.
Neither is copyleft over the app's own code.

Two things to keep in mind if these are ever changed:

- `app/build.gradle.kts` sets `noCompress += "woff2"`. Fonts that get
  re-compressed into the APK cannot be mapped out of it at runtime.
- The `@font-face` rules at the top of `../index.html` name these files
  directly, and the declared weights must match what each file actually
  contains — a variable font needs a range (`100 900`), a static one a single
  value.
