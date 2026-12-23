# Pinned NOVA catalog

The app ships **metadata only** in `app/src/main/assets/catalog.json`,
generated from the read-only camera checkout
[`Minh9897/nova`](https://github.com/Minh9897/nova) at revision:

```text
921667633abf614300731e74775a608810d0afe0
commit date 2026-12-23T12:34:56+07:00
```

## What is included

- 96 film shelf entries from `developer/src/looks.c`, matched to
  `developer/src/filmdb.c` for brand, stock, description, process, kind, ISO,
  film default grain, punch/colour/warmth approximation parameters, and group.
- Exact stored names: the shelf key is e.g. `Portrait 400`, while its canonical
  LUT record name is `Kodak Portra 400`. Variants are the exact pack record names
  returned by the camera's `feat_film_var_name` (the `look.var[]` names in
  `looks.c`), not translated labels or indices.
- 328 built-in LUT names: 326 records from
  `developer/out/card_stage/NOVALUTS.BIN` (SHA-256
  `bd14acf9eec5be24…`) plus 2 V-Log companion LUTs (`V-Log L V-Gamut`,
  `V-Log L lift`) from `developer/src/vlogluts.h`. V-Log films record their
  required companion explicitly.
- Film characteristic WB shifts (`film_wb_ab`/`film_wb_gm`) mirrored from
  `film_wb_of()` in `developer/src/feat.c`.

No LUT tables, images, fonts or other binary third-party assets are bundled.
Preview tables for built-in/film LUTs are loaded only from a user-selected
`NOVALUTS.BIN`; a mismatched or absent pack leaves missing entries explicitly
flagged (no silent success, no decorative fallback).

## Regeneration

```bash
python3 tools/generate_catalog.py \
  --nova ../nova \
  --out app/src/main/assets/catalog.json
```

The generator reads:

- `developer/src/looks.c`, `developer/src/looks.h`
- `developer/src/filmdb.c`, `developer/src/filmdb.h`
- `developer/src/feat.c`, `developer/src/lutc.c`
- `developer/src/cube.h`
- `developer/gen/mkluts.py`
- `developer/src/vlogluts.h`
- `developer/out/card_stage/NOVALUTS.BIN` (built by `mkluts.py`)

It asserts row parsing, pack record name consistency for canonical film LUTs,
variant index bounds, and 96 films. It records the NOVA commit SHA and commit
date in the JSON. `CatalogTest` pins the revision and key naming/variant counts.

## Attribution and licences

- **NOVA** camera code/docs: MIT with the Commons Clause; keep the licence text
  with any shared copies. This app uses metadata names only.
- **Film-Luts** (MIT, Yahia 2024; derived from Pat David's HaldCLUTs, CC BY-SA):
  source of many film emulation LUTs referenced by name.
- **t3mujinpack** (MIT, © 2017 João Almeida): Gold 200, UltraMax 400,
  CineStill 800T / 50D looks referenced by name.
- **Look recipes**: caduceus-ep7 (Apache-2.0), mfilm-canon-film-simulation.
- Film/brand names identify approximated stocks; NOVA Mobile is not affiliated
  with Kodak, Fujifilm, CineStill, Panasonic or other trademark owners.

Users must supply their own matching `NOVALUTS.BIN` and `.cube` assets they are
licensed to use; the app never downloads or bundles third-party binary assets.
