# SD-ready NOVA Recipe v1 fixtures

Copy `NOVAREC/` and `LUTS/` to the SD card root. Do not copy these over
`NOVA.CFG`, `NOVAPn.CFG`, `NOVALUTS.BIN`, or `DCIM`.

- `NOVAREC/R1.NVR` — shared test vector A, 214 bytes,
  SHA-256 `e3cf2d8b4b1d61d73b008151f1cff07ed3e11f3bebb7b6a7675e38cafb8ee55e`.
  Portrait 400 canonical, no Live LUT, shadows +12, green saturation −15,
  blue hue −5; CRC-32 `9EC1CD77`.
- `NOVAREC/R8.NVR` — shared test vector B, 222 bytes,
  SHA-256 `09e5c044b706f035b4e451361cdeaf8306a38ec5c336f2e8f3e1a3a922782660`.
  Same as A with `name=Warm Test`, `lut=card:WARM.CUB`, `lut_opacity=35`;
  CRC-32 `501DF89F`.
- `LUTS/WARM.CUB` — fixture B LUT (2³, red fastest, scales blue by 0.75),
  SHA-256 `d65c9c2e433291c35dbabc67b50c7f39660ee53d38ad0632a81eb4ff90b30b2d`.

Unit tests (`RecipeCodecTest`) assert byte-for-byte encode/decode equality with
both vectors; the emulator SAF export test wrote these exact hashes to card
storage (see `docs/EVIDENCE.md`).

Catalog revision: `921667633abf614300731e74775a608810d0afe0`.
App commit: the commit that added these files (see git log / MINH-99).
