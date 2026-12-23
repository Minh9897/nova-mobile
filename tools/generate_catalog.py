#!/usr/bin/env python3
"""Generate app/src/main/assets/catalog.json from a NOVA camera checkout.

Pinned source: developer/src/looks.c, developer/src/filmdb.c,
developer/src/vlogluts.h, developer/src/feat.c and the built
developer/out/card_stage/NOVALUTS.BIN (326 Live LUT records) of
https://github.com/Minh9897/nova.

Usage:
  python3 tools/generate_catalog.py --nova ../nova --out app/src/main/assets/catalog.json

No binary LUT tables are copied. Only metadata (names, groups, variants,
film parameters) is emitted. The generated JSON records the NOVA commit SHA.
"""
import argparse, hashlib, json, os, re, struct, subprocess

def parse_pack(path):
    d = open(path, "rb").read()
    assert d[:4] == b"NLUT", "not a NOVALUTS.BIN"
    n, rs = struct.unpack_from("<HH", d, 4)
    assert rs >= 2212 and len(d) >= 8 + n * rs, "truncated NOVALUTS.BIN"
    names = [d[8 + i * rs:8 + i * rs + 20].split(b"\0")[0].decode("ascii") for i in range(n)]
    groups = [d[8 + i * rs + 20] for i in range(n)]
    return names, groups, hashlib.sha256(d).hexdigest()

def parse_looks(path, pack_names):
    src = open(path, encoding="utf-8").read()
    rows = []
    for line in src.splitlines():
        line = line.strip()
        if not line.startswith('{"'):
            continue
        m = re.match(r'\{"((?:[^"\\]|\\.)*)","((?:[^"\\]|\\.)*)",\{(.*?)\},(.*)\},?\s*$', line)
        if not m:
            raise SystemExit("looks row did not parse: " + line[:80])
        name, desc, _rec, rest = m.groups()
        rm = re.match(r'([^,]+),([^,]+),([^,]+),([^,]+),([^,]+),([^,]+),([^,]+),([^,]+),\{([^}]*)\},"([^"]*)"', rest)
        if not rm:
            raise SystemExit("looks tail did not parse: " + rest[:80])
        fam, hasf, fsrc, grp, mono, lut, grain, nvar, varr, lutname = rm.groups()
        lut = int(lut); nvar = int(nvar); var = [int(x) for x in varr.split(",")]
        variants = []
        for i in range(nvar):
            if not (0 <= var[i] < len(pack_names)):
                raise SystemExit("variant index out of range for " + name)
            variants.append(pack_names[var[i]])
        if lut >= 0 and pack_names[lut] != lutname:
            raise SystemExit("canonical pack name mismatch for " + name)
        rows.append({
            "name": name,
            "description": desc,
            "group": int(grp),
            "mono": int(mono) != 0,
            "lut_name": lutname if lut >= 0 else None,
            "pack_record": lut if lut >= 0 else None,
            "default_grain": int(grain),
            "variants": variants,
        })
    return rows

def parse_filmdb(path):
    src = open(path, encoding="utf-8").read()
    out = {}
    for line in src.splitlines():
        line = line.strip()
        if not line.startswith('{"'):
            continue
        m = re.match(r'\{"((?:[^"\\]|\\.)*)","((?:[^"\\]|\\.)*)","((?:[^"\\]|\\.)*)","((?:[^"\\]|\\.)*)","((?:[^"\\]|\\.)*)","((?:[^"\\]|\\.)*)",(\d+),(\d+),(\d+),(\d+),(\d+),(\d+),(\d+),(\d+),(\d+),', line)
        if not m:
            continue
        nm, brand, stock, desc, proc, kind = m.groups()[:6]
        iso, shelf, grain, punch, colour, warmth = [int(x) for x in m.groups()[6:12]]
        out[nm] = {
            "brand": brand, "stock": stock, "description": desc,
            "process": proc, "kind": kind, "iso": iso,
            "punch": punch, "colour": colour, "warmth": warmth,
            "db_grain": grain,
        }
    return out

FILM_WB = {2:(3,0),4:(4,-1),8:(4,0),9:(3,-1),10:(7,1),11:(6,0),12:(4,0),13:(3,0),
           18:(1,2),19:(1,2),20:(1,2),24:(4,-1),34:(3,0),35:(5,0),36:(4,1),37:(2,0),
           38:(5,0),67:(-7,1),68:(3,0)}

def parse_vlog_names(path):
    src = open(path, encoding="utf-8").read()
    m = re.search(r'vlog_lut_name\s*\[[^\]]*\]\s*=\s*\{(.*?)\};', src, re.S)
    if not m:
        raise SystemExit("vlog_lut_name not found")
    return re.findall(r'"([^"]+)"', m.group(1))

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--nova", default="../nova")
    ap.add_argument("--out", default="app/src/main/assets/catalog.json")
    a = ap.parse_args()
    nova = os.path.abspath(a.nova)
    pack = os.path.join(nova, "developer/out/card_stage/NOVALUTS.BIN")
    names, groups, pack_sha = parse_pack(pack)
    looks = parse_looks(os.path.join(nova, "developer/src/looks.c"), names)
    filmdb = parse_filmdb(os.path.join(nova, "developer/src/filmdb.c"))
    vlog_names = parse_vlog_names(os.path.join(nova, "developer/src/vlogluts.h"))
    groups_src = open(os.path.join(nova, "developer/src/looks.c"), encoding="utf-8").read()
    gm = re.search(r'look_groups\[\]\s*=\s*\{(.*?)\};', groups_src)
    look_groups = re.findall(r'"([^"]*)"', gm.group(1))
    rev = subprocess.check_output(["git", "-C", nova, "rev-parse", "HEAD"], text=True).strip()
    commit_date = subprocess.check_output(["git", "-C", nova, "show", "-s", "--format=%cI", rev], text=True).strip()

    films = []
    for idx, l in enumerate(looks, start=1):
        db = filmdb.get(l["name"], {})
        wb_ab, wb_gm = FILM_WB.get(idx, (0, 0))
        companion = None
        if l["name"] == "V-Log L":
            companion = "V-Log L V-Gamut"
        elif l["name"].startswith("V-Log L (709"):
            companion = "V-Log L lift"
        films.append({
            "name": l["name"],
            "description": db.get("description") or l["description"],
            "brand": db.get("brand", ""),
            "stock": db.get("stock", ""),
            "process": db.get("process", ""),
            "kind": db.get("kind", ""),
            "iso": db.get("iso", 0),
            "group": look_groups[l["group"]] if l["group"] < len(look_groups) else "",
            "group_index": l["group"],
            "mono": l["mono"],
            "default_grain": l["default_grain"],
            "punch": db.get("punch", 3),
            "colour": db.get("colour", 3),
            "warmth": db.get("warmth", 3),
            "canonical_lut": l["lut_name"],
            "variants": l["variants"],
            "vlog_companion": companion,
            "film_wb_ab": wb_ab,
            "film_wb_gm": wb_gm,
        })
    builtin_luts = names + vlog_names
    out = {
        "format": "nova-mobile-catalog/1",
        "nova_revision": rev,
        "nova_commit_date": commit_date,
        "nova_repo": "https://github.com/Minh9897/nova",
        "pack": {
            "file": "developer/out/card_stage/NOVALUTS.BIN",
            "record_count": len(names),
            "record_size": 2212,
            "sha256": pack_sha,
        },
        "look_groups": look_groups,
        "builtin_luts": builtin_luts,
        "pack_lut_count": len(names),
        "vlog_builtin_luts": vlog_names,
        "films": films,
        "provenance": {
            "generator": "tools/generate_catalog.py",
            "sources": [
                "developer/src/looks.c",
                "developer/src/looks.h",
                "developer/src/filmdb.c",
                "developer/src/filmdb.h",
                "developer/src/feat.c",
                "developer/src/lutc.c",
                "developer/src/cube.h",
                "developer/src/vlogluts.h",
                "developer/gen/mkluts.py",
                "developer/out/card_stage/NOVALUTS.BIN",
            ],
            "notes": "Metadata names only. No LUT tables or third-party assets are bundled; a user-selected matching NOVALUTS.BIN supplies preview tables.",
        },
    }
    os.makedirs(os.path.dirname(a.out), exist_ok=True)
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(out, f, indent=2, ensure_ascii=False)
        f.write("\n")
    print(f"wrote {a.out}: {len(films)} films, {len(builtin_luts)} builtin LUT names, revision {rev[:12]}")

if __name__ == "__main__":
    main()
