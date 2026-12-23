# NOVA Mobile

Companion Android app for [NOVA](https://github.com/Minh9897/nova), the SD-card
firmware mod for the Panasonic Lumix GX80 / GX85 / GX7 Mark II.

The app is an offline recipe/preset editor for NOVA:

- create, edit, duplicate, organise and delete **NOVA recipes**
- choose a NOVA film simulation, strength, tone, colour mixer, white balance and grain
- import `.cube` LUTs and set LUT base/opacity
- preview adjustments on the user's own photos (before/after)
- export recipes (and any referenced LUTs) to the camera SD card in the
  format consumed by NOVA's camera-side recipe importer

NOVA's existing eight camera profiles (`NOVAP1.CFG` … `NOVAP8.CFG`) are full
snapshots of `NOVA.CFG`. Recipes are intentionally smaller: they only carry
image-rendering settings and leave exposure, video, Fn assignments and
interface settings untouched. The camera-side importer and quick-pick UI live
in the NOVA repository.

## Status

Planning / initial scaffolding. Implementation is tracked in the Multica
**Nova** project:

- mobile app issue: MINH-98 (NOVA Mobile: Android APK recipe editor with SD-card export)
- camera-side recipe import / quick-pick issue: MINH-97 (Camera recipes: import NOVA Mobile presets from SD card + quick-pick in NOVA launcher)

## Planned stack

- Kotlin + Jetpack Compose (Android)
- Room for offline recipe storage
- OpenGL ES for photo previews
- Storage Access Framework for SD-card export (no server, account or network required)

## Related repository

- Camera firmware mod: <https://github.com/Minh9897/nova>
