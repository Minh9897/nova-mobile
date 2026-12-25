# NOVA Mobile

Companion Android app for [NOVA](https://github.com/Minh9897/nova), the SD-card
firmware mod for the Panasonic Lumix GX80 / GX85 / GX7 Mark II.

An offline recipe editor, approximate photo preview and SD-card exporter for
**NOVA Recipe v1** (`.NVR`). Works without a camera card for library, editing
and preview; no account, network, telemetry or mandatory permission prompt.

## What it does

Tap a recipe to edit it. **Recipe** holds the phone and camera names, photo
picker, sharing and direct export. Swipe the tabs to reach **Film**, **LUT**,
**WB**, **Tone**, **Color** and **Grain**. Hold the preview to compare with the
original. **Save** stores changes on the phone and returns to the library or
gallery where you started. Back lets you save, discard or keep editing.

In **Slots**, assign recipes to R1–R8. Check the rows you want to copy and tap
**Review export**. Verify names, occupied slots and LUTs before confirming.
**Change → Unassign on phone** keeps the card file; deleting card files is a
separate action. Eject the card in Android, then use **Tools → Recipes** on the
camera. Turn the dial to preview, press SET to apply or Back to cancel.

- **Library** — create, import, edit, rename, favorite, duplicate, delete and
  search recipes (not limited to eight). In the editor, select existing tags
  or add new ones, separated by commas. Filter by **Any (OR)** or **All (AND)**
  of the selected tags. The gallery uses the same filters: tap the large photo
  to switch between preview and original, or hold for a quick comparison.
  **Edit recipe** opens the editor directly. Use **Preview** in the library to
  assign or unassign camera slots without leaving the library.
  Slot assignments stay on the phone until
  exported to the card. Named rows show film, LUT, favorite, assigned slot
  badges and pending-export state. Delete lists affected slots and never
  deletes shared LUTs, other recipes or card files.
- **Recipe groups** — switch from **Flat** to **Grouped** to stack recipes
  with identical or nearly identical image settings. Names, tags, descriptions
  and favorites do not affect matches. Film, variant, LUT and base must match;
  smaller differences in adjustments score higher. Scores of 92% or more
  group automatically, while 75–91% offers a comparison before grouping.
  Expand a stack and open a recipe’s menu to compare differences, choose a
  primary or **Group with…** other recipes manually. **Decouple** keeps one
  recipe separate; **Ungroup all** keeps every member separate. Use **Allow
  auto-grouping** to opt back in. Groups stay on this phone; edits and exports
  remain independent. **Compare settings → Merge…** deletes a copy after
  confirmation, for identical or similar recipes (75% or more, same film,
  variant, LUT and base). The kept recipe retains its settings and details and
  takes over the other recipe’s slots; the other recipe’s differing settings
  are discarded. Card files stay unchanged.
- **Recipe editor** — Film (catalog shelf names, valid variants, strength),
  Live LUT (built-in pack name or imported card `.cube`/`.CUB`, base, opacity),
  WB (Film WB + manual shifts), Tone, 8-band Color (saturation/hue), labelled
  still Grain. Defaults are neutral: no film/LUT, canonical, both strengths 100,
  camera base, Film WB on, manual WB/tone/mixer zero, film-default Lumix grain.
  **Import metadata JSON** updates the open recipe's phone-only details; save the
  recipe to keep the changes. Use a JSON object such as
  `{"title":"Sunset","description":"Warm light","tags":["warm","travel"]}`.
  Each field is optional; omitted fields remain unchanged, and an empty string
  or empty tags array clears that field. Camera settings and name are unchanged.
- **Photo preview** — Android Photo Picker or system document picker, EXIF
  rotation, screen-sized sampling, read-only source; generated license-cleared
  test chart when no photo is selected. Press-and-hold original comparison,
  explicit “Approximate preview” label, explicit warnings for missing assets.
- **Custom LUTs** — tap **LUTs** beside **Slots**, then **Add LUT** to pick a
  `.cube` or `.CUB` file. Use **Share** to send the file through a chat app.
  **Remove** deletes only the phone’s imported copy after confirmation. If a
  recipe uses it, change that recipe’s LUT first. Files on the SD card stay
  intact and can be imported again on the next card sync.
  Import validates 3D sizes 2…65, valid domains and exactly
  N³ finite RGB triples; rejects 1D/shaper, malformed, truncated and oversized
  inputs with actionable feedback. Files are copied into app storage (no URI
  dependency), identical content is deduplicated, different files with the same
  name are distinguished, and a case-insensitive card collision allocates a
  free 8.3 name and updates the reference.
- **NVR share/import** — `NOVA Recipe v1` encode/decode with strict bytes, field
  order, canonical decimals, CRC-32/ISO-HDLC and range/contract validation.
  Imports are always new recipes. Descriptions and tags stay on the phone and
  are not included in `.NVR` files. Valid recipes with unresolved references
  are kept as visibly incomplete drafts and export is blocked until resolved.
  `ACTION_SEND`/`ACTION_VIEW` intents and system picker are supported.
- **Direct card mode** — Android remembers the `NOVAREC` and optional `LUTS`
  folders. On selection and launch the app loads recipes, imports and deduplicates
  LUTs, and reports conflicts without replacing local edits. Assigned recipes
  offer **Save & review export** in the editor.
- **Slots & SD export** — R1–R8 independent of P profiles. Reads existing slot
  names when available, preflights selected changes, requires confirmation to
  replace occupied slots, writes required LUTs first then recipes, verifies
  read-back, refuses provider-renamed results such as `R1 (1).NVR`, preserves
  previous contents via safe rename or verified app-private backup with restore,
  reports per-slot results on interruption, and keeps retries from corrupting
  successful slots. A separate explicit card-clear action deletes only chosen
  `NOVAREC/Rk.NVR` files. `NOVA.CFG` and `NOVAPn.CFG` are never written.
- **Catalog** — metadata pinned to NOVA commit
  `921667633abf614300731e74775a608810d0afe0`; no third-party LUT tables or image
  assets are bundled. A user-selected matching `NOVALUTS.BIN` supplies preview
  tables and entry availability; mismatches are explained and unavailable
  entries flagged. See [docs/CATALOG.md](docs/CATALOG.md).

## Build (reproducible clean checkout)

Requirements:

- JDK 17 (`JAVA_HOME` set). JDK 17.0.21 was used for the recorded build.
- Android SDK with `platforms;android-35` and `build-tools;35.0.0`
  (`ANDROID_HOME` set, or `local.properties` with `sdk.dir=...`).
- Network access on the first Gradle run to resolve pinned dependencies.

```bash
# From a clean checkout of this repository
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Optional emulator test (an Android emulator/device connected with API 26+):

```bash
./gradlew :app:connectedDebugAndroidTest
```

- Gradle wrapper: 8.9; Android Gradle Plugin 8.7.3; Kotlin 2.0.21; Compose BOM
  2024.10.01; Room 2.6.1; compileSdk/targetSdk 35; minSdk 26.
- Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`
- Install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- Launch: `adb shell am start -n com.nova.mobile/.MainActivity`
- No signing keys or service credentials are stored in Git. The debug build uses
  the standard Android debug keystore generated locally.

The exact recorded build checksum, device evidence and pending real-card/camera
checks are in [docs/EVIDENCE.md](docs/EVIDENCE.md). Current app version is
**1.2.0** (versionCode 5): adds recipe groups (similarity matching, compare,
merge, decouple), recipe tags with Any/All filtering, metadata JSON import,
custom LUT management (import, share, remove, deduplicate) and gallery preview
comparison. Includes 1.1.2 (`fsync` before SAF export success), 1.1.1 (direct
card mode, fixed built-in film/LUT pink preview, long-name card LUT import) and
1.1.0. v1.0.0 was the initial MINH-99 submission.

## SD-ready fixtures (for MINH-100)

Generated by the same codec and verified byte-for-byte by unit tests:

```text
artifacts/sd-ready/NOVAREC/R1.NVR   # fixture A, 214 bytes
artifacts/sd-ready/NOVAREC/R8.NVR   # fixture B, 222 bytes
artifacts/sd-ready/LUTS/WARM.CUB    # fixture B LUT, red changes fastest
```

Copy `NOVAREC/` and `LUTS/` onto the SD card root, keeping any existing
`NOVALUTS.BIN` and unrelated files. Catalog revision:
`921667633abf614300731e74775a608810d0afe0`. App commit: see the repository
commit that added this file / the MINH-99 comment.

## Documentation

- [docs/CATALOG.md](docs/CATALOG.md) — catalog regeneration, pinned revision and attribution.
- [docs/EVIDENCE.md](docs/EVIDENCE.md) — verification commands, emulator evidence,
  screenshots and real-card/camera checks still pending.
- Screenshots: `docs/screenshots/` (library, editor, missing-LUT draft, preview,
  original hold comparison, slots, export review/report, offline restart).

## Boundary

Only this repository (`nova-mobile`) is implemented. The NOVA camera checkout
was used read-only as reference for catalog metadata and the shared recipe
interface. Camera-side import/quick-pick is tracked separately in MINH-100.
