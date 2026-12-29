#!/usr/bin/env python3
"""swap_program.py PACK APP OUT [DATA]: writes the web pack PACK (KPK2, from
cythera-web's pack_game example) to OUT with the program's forks replaced by
APP's, a folder holding Cythera.data and Cythera.rsrc as grimoire's
utilities/app_patch.mjs writes them. The program is the pack's one APPL file
with creator Delv. app_patch.mjs accepts only Cythera 1.0.4's program, and
the installed folder's program is byte for byte cythera-reference's
Cythera.hqx (25 October 2026), so APP built from either fits the pack.

With DATA, a folder with "Cythera Data.data" and, if present, "Cythera
Data.rsrc", the forks of the pack's one file named Cythera Data are replaced
by those too (build.sh's DATA, for the mods). With no resource fork in the
folder, as for a mod made as a Magpie patch, the pack's is kept. For the
Spanish version both forks are in the folder.

A KPK2 pack is "KPK2", a 32-bit count, then per file: a 16-bit name length,
the name, type, creator, 16-bit Finder flags, then the data fork and the
resource fork, each a 32-bit length and its bytes (the fork's
append_web_pack_files). All big-endian.
"""
import pathlib, struct, sys

pack_path, app_dir, out_path = sys.argv[1:4]
data_dir = sys.argv[4] if len(sys.argv) > 4 else None
pack = pathlib.Path(pack_path).read_bytes()
if pack[:4] != b"KPK2":
    sys.exit(f"{pack_path} is not a KPK2 web pack")
data = pathlib.Path(app_dir, "Cythera.data").read_bytes()
rsrc = pathlib.Path(app_dir, "Cythera.rsrc").read_bytes()
scenario = None
if data_dir:
    scenario_rsrc = pathlib.Path(data_dir, "Cythera Data.rsrc")
    scenario = (pathlib.Path(data_dir, "Cythera Data.data").read_bytes(),
                scenario_rsrc.read_bytes() if scenario_rsrc.exists() else None)

count, = struct.unpack_from(">I", pack, 4)
at, out, found, swapped = 8, bytearray(pack[:8]), [], []
for _ in range(count):
    start = at
    name_len, = struct.unpack_from(">H", pack, at); at += 2
    name = pack[at:at + name_len].decode("utf-8"); at += name_len
    kind, creator = pack[at:at + 4], pack[at + 4:at + 8]; at += 10
    data_len, = struct.unpack_from(">I", pack, at); at += 4
    at += data_len
    rsrc_len, = struct.unpack_from(">I", pack, at); at += 4
    rsrc_at = at
    at += rsrc_len
    head = pack[start:start + 2 + name_len + 10]
    if kind == b"APPL" and creator == b"Delv":
        found.append(name)
        out += head + struct.pack(">I", len(data)) + data + struct.pack(">I", len(rsrc)) + rsrc
        print(f"{name}: forks replaced ({data_len} + {rsrc_len} bytes, now {len(data)} + {len(rsrc)})")
    elif scenario and name.split("/")[-1] == "Cythera Data":
        swapped.append(name)
        new_data = scenario[0]
        new_rsrc = scenario[1] if scenario[1] is not None else pack[rsrc_at:rsrc_at + rsrc_len]
        out += head + struct.pack(">I", len(new_data)) + new_data + struct.pack(">I", len(new_rsrc)) + new_rsrc
        print(f"{name}: forks replaced ({data_len} + {rsrc_len} bytes, now {len(new_data)} + {len(new_rsrc)})")
    else:
        out += pack[start:at]
if at != len(pack):
    sys.exit(f"{pack_path}: {len(pack) - at} bytes after the last file")
if len(found) != 1:
    sys.exit(f"{pack_path}: the count of programs is {len(found)}, not one")
if scenario and len(swapped) != 1:
    sys.exit(f"{pack_path}: {len(swapped)} files named Cythera Data found, not one")
pathlib.Path(out_path).write_bytes(out)
