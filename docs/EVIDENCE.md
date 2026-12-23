# Verification evidence — MINH-99

Date: 2026-12-23. Catalog pinned to NOVA revision
`921667633abf614300731e74775a608810d0afe0`.

## Build environment

- JDK 17: Temurin `17.0.21.1+2` (`JAVA_HOME` set).
- Android SDK: `platforms;android-35`, `build-tools;35.0.0`,
  `platform-tools`; emulator system image
  `system-images;android-35;google_apis;x86_64`.
- Gradle wrapper 8.9; Android Gradle Plugin 8.7.3; Kotlin 2.0.21;
  Compose BOM 2024.10.01; Room 2.6.1; compileSdk/targetSdk 35; minSdk 26.
- No signing keys or service credentials in Git; debug APK uses the local
  debug keystore.

## Reproducible clean-checkout commands and results

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew :app:connectedDebugAndroidTest
```

Recorded results (final code state):

- `:app:assembleDebug` — **BUILD SUCCESSFUL**
- `:app:testDebugUnitTest` — **43 tests, 0 failed** (`BUILD SUCCESSFUL`)
- `:app:lintDebug` — **0 errors** (only dependency-version update warnings)
- `:app:connectedDebugAndroidTest` — **1 test passed** on `nova_test(AVD) - 15`
  (API 35)

Final debug APK:

- Path: `app/build/outputs/apk/debug/app-debug.apk`
- Version: 1.1.2 (versionCode 4; adds SAF fsync before success)
- SHA-256:
  `ad08dfaca224ace8d1812ce2089f026c2727671d6b6f6aa695d3635c925f0353`
- v1.1.1 LUT preview/LUT import fixes: SHA-256
  `e9c97a455a6e8ea8f7236e145d63afa79587d397fa21d443db011f31f5cabf87`
- v1.1.0 direct card mode: 10,063,368 bytes, SHA-256
  `3fdcfb60efa04839daa5b6884e0b93b7338a8c5957315af07e3e5ba387f6b111`
- v1.0.0 initial submission: 10,214,046 bytes, SHA-256
  `f736c257bdc44ec99a9e5b86923ad76f6f8b72298242bb9505eb9375391e969e`
- Install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- Launch: `adb shell am start -n com.nova.mobile/.MainActivity`

## Automated test coverage

Unit tests (`app/src/test/java/com/nova/mobile/`):

- **`RecipeCodecTest`** — fixture **A** encodes/decodes byte-for-byte (214 bytes,
  CRC-32 `9EC1CD77`); fixture **B** encodes/decodes byte-for-byte (222 bytes,
  CRC-32 `501DF89F`); removing `WARM.CUB` produces a missing-LUT refusal, not a
  film-only success; built-in LUT + non-canonical variant round trip; signed
  limits; V-Log base card LUT and required film companion LUT; rejects flipped
  byte/bad CRC, truncated final LF, trailing bytes, BOM, CRLF, non-ASCII,
  version 2, duplicate/extra line, path traversal, lowercase card stem,
  overlong built-in name, strength 101, seven hue values, leading zero/plus,
  negative zero, overflow, vlog with a film and vlog without card LUT — all
  checked with fresh CRCs where the contract is structural.
- **`CatalogTest`** — 96 films, 326 pack + 2 V-Log built-in names, exact stored
  names (`Portrait 400` shelf key vs `Kodak Portra 400` canonical LUT), variant
  names, pinned revision.
- **`CubeParserTest`** — 2³ fixture with red-fastest node order and trilinear
  sampling; 65³ accepted; valid non-unit domain; rejects size 1/66, 1D/shaper,
  data before size, truncated/wrong counts, malformed line, NaN, invalid
  domain, duplicate/unsupported keywords, oversized >16 MB; synthetic
  `NOVALUTS.BIN` parse/truncation/magic/duplicate checks.
- **`PreviewRendererTest`** — identity recipe leaves patches unchanged; LUT 0%
  keeps base, 100% uses full table, 35% blends from base; WARM cube data; missing
  built-in/card/film-table assets explicitly flagged; film strength 0 identity
  with Film WB off; mono desaturation; WB/tone/colour/grain transforms; grain
  deterministic.
- **`LatestRequestRunnerTest`** — newer edit result wins; stale background work
  cannot replace it; cancellation prevents delivery.
- **`RepositoryTest`** — `.cube` validation/copy/dedup, distinct files with
  identical names disambiguated (`WARM (2)`, stem `WARM2`), shared asset kept
  when deleting a recipe, slot references cleared, slot replacement clears
  exported state, local unassign, duplicate identity without slot copy.
- **`NvrImportTest`** — valid import always creates a new recipe (identical
  names do not replace); valid missing-LUT recipe becomes a visibly incomplete
  draft and export blocked until the asset is located; invalid bytes rejected
  without saving; unknown film unresolved draft.
- **`ExportServiceTest`** — direct card mode (v1.1.0): `importCardContents()`
  loads card R1/R8 + `LUTS/WARM.CUB`, binds synced slots, resolves card LUT refs,
  is idempotent on re-run and leaves card files untouched; differing local slot
  kept and reported as conflict; invalid card `R2.NVR` reported without
  importing; edit card-loaded recipe → `preflight`/`execute` writes edited
  `R1.NVR` back after confirmation and next reload sees it synced. Existing
  tests: A/B + WARM written and read-back verified; only
  selected slots exported; identical case-insensitive LUT reused; different
  content collision allocates free 8.3 name and updates the reference; occupied
  slot confirmation + replace; safe-rename backup removed on success; no-rename
  verified backup restored byte-identically on write failure; provider-created
  `R1 (1).NVR` refused and previous contents restored; interrupted export keeps
  successful slots and retry does not corrupt/re-write them; permission loss
  mid-export reports per-slot failures with card untouched; missing folders
  actionable errors; separate card-clear deletes only selected `Rk.NVR` files;
  scans existing slot names.

Instrumented test (`app/src/androidTest/java/com/nova/mobile/PersistenceInstrumentedTest.kt`):
Room database closed/reopened on the emulator; recipe fields, imported LUT
reference, favorite, slot assignment and exported fingerprint survive reopen;
slot replacement clears exported state and persists after another reopen.

## Emulator exercise (API 35)

- AVD `nova_test`, Android 15 / API 35, `google_apis`, x86_64, 1080×2400,
  headless with software graphics (`-gpu off`; the swiftshader backend
  segfaulted on this host).
- Installed the final APK and imported fixture A (`R1.NVR`) and fixture B
  (`R8.NVR`) through the system document picker. B first appeared as an
  incomplete draft with `Missing card LUT 'WARM.CUB'`; importing `WARM.CUB`
  resolved it. (Screenshots 02, 05, 06.)
- Selected the generated 1200×800 photo via the Android Photo Picker
  (`/sdcard/Pictures/nova_test_photo.jpg`). Source SHA-256 before and after
  preview:
  `9ba1675fbd3d91d91f6f65d2c06fb1187216d224e9f95149d1009cbf8b4ad210`
  (unchanged). Hold-to-compare showed `Original (hold)` without resetting edits
  (screenshot 07). Preview always labelled **Approximate preview** and flagged
  the missing film table when no `NOVALUTS.BIN` was selected (screenshot 03).
- Selected camera `NOVALUTS.BIN` (326 records, 721,120 bytes) via About:
  `Selected pack matches the pinned build`, 0 missing/0 extra (screenshot 08).
- SAF card test on emulator external storage `/sdcard/NOVA_SD`
  (NOVAREC + LUTS folders picked individually; root selection was denied by
  Android). Pre-existing unrelated files: `NOVA.CFG`, `NOVAREC/NOTES.txt`,
  `NOVAREC/R2.NVR`, `LUTS/OTHER.CUB`.
  - Exported selected R1 (A) and R8 (B). Read-back hashes on card:
    - `NOVAREC/R1.NVR` =
      `e3cf2d8b4b1d61d73b008151f1cff07ed3e11f3bebb7b6a7675e38cafb8ee55e`
      (214 B, equals `artifacts/sd-ready/NOVAREC/R1.NVR`)
    - `NOVAREC/R8.NVR` =
      `09e5c044b706f035b4e451361cdeaf8306a38ec5c336f2e8f3e1a3a922782660`
      (222 B, equals `artifacts/sd-ready/NOVAREC/R8.NVR`)
    - `LUTS/WARM.CUB` =
      `d65c9c2e433291c35dbabc67b50c7f39660ee53d38ad0632a81eb4ff90b30b2d`
  - Unrelated files stayed byte-identical:
    `NOVA.CFG` =
    `e0dc1641ad736097719431f503977de2208cbf590c7135f41ea2c8db38aec571`,
    `NOVAREC/R2.NVR` =
    `09e5c044b706f035b4e451361cdeaf8306a38ec5c336f2e8f3e1a3a922782660`,
    `NOVAREC/NOTES.txt` =
    `f660a7996deacfbc7560e4240054a8ad82eb02fe25a95064257e07084bcacb85`,
    `LUTS/OTHER.CUB` =
    `d65c9c2e433291c35dbabc67b50c7f39660ee53d38ad0632a81eb4ff90b30b2d`.
  - Edited R1's variant, saved → pending export; preflight showed occupied R1
    and required replacement confirmation; `Replace and export` succeeded and
    safe-rename backup did not linger. Re-exporting fixture A replaced R1, R8
    reported `Already up to date on card`, WARM reported
    `Reused existing identical WARM.CUB` (screenshot 12; no duplicate LUT).
  - Separate card-clear action deleted only selected `R2.NVR`; R1, R8, LUTS,
    NOTES and NOVA.CFG remained untouched (screenshot 17). R2 was restored later
    for the final card state.
  - One real-bug finding during emulator exercise: SAF `createDocument` initially
    used the bare tree URI and failed with `Invalid URI`; fixed to build the tree
    root document URI. Failure path correctly reported no recipes written and
    no partial files.
- Offline restart: disabled Wi-Fi/mobile data, force-stopped and relaunched;
  library recipes and slots persisted, editor reopened offline (screenshots 15,
  16). Persistence also survived `adb install -r`.
- Android share intent / picker: `Share` writes a `.NVR` through `FileProvider`
  and launches `ACTION_SEND`; `ACTION_SEND` / `ACTION_VIEW` filters import a
  stream as a new recipe (logic covered by `NvrImportTest`).

## Direct card mode (v1.1.0) verification

- Added after MINH-99 camera-side handoff: persisted SAF folders auto-load
  `NOVAREC/R1..R8.NVR` into the local library (bound to their slots) and
  `LUTS/*.CUB` into local app storage on folder selection and on app launch;
  reload is idempotent; local conflicts are not overwritten silently.
- Editor shows **Save & write card (R1…)** for assigned recipes: saves locally,
  runs the same preflight, shows occupied-slot replacement confirmation, writes
  through SAF with safe rename/backup + read-back verification, then refreshes
  card state.
- Emulator API 35 end-to-end: persisted `/sdcard/NOVA_SD` folders auto-loaded
  3 card recipes (`R1`, `R2`, `R8`) and WARM LUT on launch
  (`18_direct_card_autoload_library.png`); editor showed the direct write button
  (`19_direct_card_editor_write_button.png`); changed variant of `R1` to
  `Kodak Portra 400 +`, confirmed **Replace and write**, got `R1: OK — Replaced
  R1.NVR` (`20_direct_card_write_report.png`); card R1 header now contains
  `variant=Kodak Portra 400 +`.
- Boundary unchanged: camera `NOVA.CFG` / `NOVAPn.CFG` and camera profiles are
  never read or written; only `NOVAREC/Rk.NVR` and `LUTS/*.CUB` are accessed
  after the user selects those folders.

## v1.1.1 LUT preview / Ricoh LUT fixes

- **Pink/magenta preview root cause:** `NovaPack.lut9Sample` returned Q8 codes
  (0..65280), but `NovaPack.sampleRgb` treated them as 0..255 before YCbCr→RGB
  reconstruction, so every sampled built-in film/LUT table clipped to near
  magenta (R≈255, G≈0, B≈255). `sampleRgb` now converts Q8→8-bit by dividing by
  256. Regression tests: `CubeParserTest` identity 9-cube returns neutral gray;
  `PreviewRendererTest.builtinAndFilmPackPreviewDoesNotTurnPink` renders gray
  through built-in and film identity tables and asserts no pink cast.
- **Ricoh/custom LUT not in preset:** card LUT import only accepted 8.3 names
  and the extension filter only matched `.CUB`; now it scans `.cube`/`.cub`/
  `.CUB` (case-insensitive), accepts long/non-8.3 names via
  `repository.importCube(..., requestedStem = null)`, allocates an 8.3 card stem,
  and reports a note (e.g. `ricoh-positive.cube` → `RICOHPOS.CUB`). Library also
  adds **Import .cube LUT** for any `.cube` file via Android picker.
  `ExportServiceTest.directCardImportAcceptsLongCubeFilenameAndListsIt` covers
  import, note, stem allocation and idempotent reload.
- **Emulator API 35 verification:** seeded the pinned `NOVALUTS.BIN`; film
  `Portrait 400` and built-in LUT `Teal & Orange` previews rendered with no pink
  cast (`21_film_preview_fixed.png`, `22_lut_preview_fixed.png`); selected card
  LUTS folder containing `ricoh-positive.cube` → UI reported imported as
  `RICOHPOS.CUB` and listed note (`23_ricoh_lut_imported.png`); LUT picker shows
  `Card: RICOHPOS.CUB — ricoh-positive (33³, 862562 B)`
  (`24_ricoh_lut_in_picker.png`) and applying it updates the recipe
  (`25_ricoh_lut_applied_preview.png`).
- Ricoh LUTs are custom card LUTs: they appear under **Editor → LUT → Change**
  (Card category), not in the pinned **Film** catalog list.

## v1.1.2 empty R2.NVR after phone export

- Phone DB showed slot 2 recipe `test` (`exportName=TEST`, LUT `card:RICOHBW.CUB`,
  base camera) with `exportedFingerprint=ffa43d3a…` at 2026-12-23 20:24:34,
  matching the 202-byte encoded NVR; the card's `NOVAREC/R2.NVR` was 0 bytes
  (created 20:24) — the card was removed shortly after export. `SafCardFs.write`
  closed the stream but did not `fsync`, so the app's read-back hit page cache
  and reported success while the on-card file was still zero on disc.
- Fix: `SafCardFs.write` now opens via `openFileDescriptor(uri, "wt")` and calls
  `fd.sync()` after flush before closing; success still requires read-back match.
- Repaired the existing card `NOVAREC/R2.NVR` (202 bytes, SHA-256 `ffa43d3a…`,
  CRC32 `E9DD5A6B`) matching the phone DB recipe and verified on host.
- Unit tests: 43 passed; lint 0 errors; v1.1.2 APK installed on phone via adb
  (USB debugging), versionCode 4 / versionName 1.1.2.

## Screenshots (`docs/screenshots/`)

| File | Shows |
|---|---|
| `01_library.png` | Library with recipes, film/LUT lines, badges |
| `02_editor_imported_draft_or_recipe.png` | Imported fixture A editor + approximate warning |
| `03_editor_photo_preview.png` | Selected photo, Approximate preview, explicit missing-table warning |
| `04_photo_picker.png` | System picker |
| `05_editor_missing_lut_draft.png` | Fixture B incomplete draft + missing `WARM.CUB` blocked export |
| `06_editor_warm_test_resolved_after_lut_import.png` | Resolved after importing `WARM.CUB` |
| `07_original_hold_compare.png` | Press-and-hold `Original (hold)` comparison |
| `08_about_catalog_pack.png` | Pinned catalog revision + matched `NOVALUTS.BIN` |
| `09_slots_initial.png` | Slot screen / folder selection entry |
| `10_slots_assigned_folders.png` | Assigned R1/R8, folders selected, card slot names read |
| `11_export_review.png` | Preflight review: destination, LUT copies |
| `12_export_report.png` | Per-LUT/per-slot results (final run: reuse/up-to-date/replace) |
| `13_slots_after_export.png` | Synced slots after export |
| `14_export_replace_confirmation.png` | Occupied slot replacement confirmation |
| `15_offline_restart_library.png` | Library after offline force-stop/restart |
| `16_offline_editor_reopened.png` | Editor reopened offline |
| `17_card_clear_report.png` | Separate card-clear result (only selected R2 deleted) |
| `18_direct_card_autoload_library.png` | v1.1.0 auto-loaded card recipes (R1/R2/R8) in library |
| `19_direct_card_editor_write_button.png` | v1.1.0 editor with **Save & write card (R1)** |
| `20_direct_card_write_report.png` | v1.1.0 direct card write result (`Replaced R1.NVR`) |
| `21_film_preview_fixed.png` | v1.1.1 film preview with NOVALUTS pack — no pink cast |
| `22_lut_preview_fixed.png` | v1.1.1 built-in LUT preview — no pink cast |
| `23_ricoh_lut_imported.png` | v1.1.1 long-name `ricoh-positive.cube` imported as `RICOHPOS.CUB` |
| `24_ricoh_lut_in_picker.png` | v1.1.1 Ricoh LUT listed as Card LUT in picker |
| `25_ricoh_lut_applied_preview.png` | v1.1.1 Ricoh card LUT applied to recipe |

## Clearly separate: verified vs still pending

**Verified here**

- Recipe v1 byte-exact codec against shared vectors A/B, CRC, validation and
  negative cases; .cube import validation/dedup/naming; catalog pinning and
  names/variants; approximate preview transforms, LUT opacity/base behavior,
  stale-job protection; draft/import semantics; export preflight/write/read-back,
  collision allocation, replacement confirmation, backup/restore, provider
  rename refusal, interruption/retry, card-clear isolation; Room persistence;
  SAF export on emulated API 35 storage with exact hashes; offline restart;
  source photo byte-unchanged.

**Still pending (not claimed)**

- Physical SD card/provider matrix and removal/reinsertion on real hardware
  (only emulator external-storage Documents provider exercised).
- Actual Panasonic GX80/GX85/GX7 II camera reading these files / Fn quick-pick
  (MINH-100 camera-side implementation). No camera compatibility claim is made
  from phone/emulator round trips.
- Real camera JPEG pipeline pixel parity: the phone preview is explicitly
  **approximate**; film LUT rendering only becomes table-exact for pack entries
  when the user supplies a matching `NOVALUTS.BIN`, and broadcast/display
  colour management on the phone differs from the camera.
- Real-card V-Log/film rendering and RAW/live-video grain (grain is labelled a
  stills-JPEG approximation).

## SD-ready export for MINH-100

- `artifacts/sd-ready/NOVAREC/R1.NVR` — fixture A (214 B)
- `artifacts/sd-ready/NOVAREC/R8.NVR` — fixture B (222 B)
- `artifacts/sd-ready/LUTS/WARM.CUB` — fixture B LUT (74 B)
- Catalog revision: `921667633abf614300731e74775a608810d0afe0`
- App commit: the commit that added this evidence (see `git log` / MINH-99).
