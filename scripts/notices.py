#!/usr/bin/env python3
"""Writes the tables of THIRD_PARTY_NOTICES.md from app/src/main/assets/licenses.tsv, the one list of what others made."""
from pathlib import Path

root = Path(__file__).resolve().parent.parent
rows = [l.split("\t") for l in (root / "app/src/main/assets/licenses.tsv").read_text().splitlines() if l and not l.startswith("#")]
SECTIONS = {"app": "Models and data inside the APK", "download": "Models the app downloads when the user asks",
            "library": "Libraries inside the APK",
            "mac": "On the owner's Mac only (`-PmacMode=true`), not in this app"}
out = ["# Third-party software and models", "",
       "Made by `scripts/notices.py` from `app/src/main/assets/licenses.tsv`, which the app's About page shows too. Change that file,",
       "then run the script. `LicensesTest` fails when a dependency of the release build has no row.", "",
       "Nothing here is changed by us, except the pairing and adb client from Shizuku-Next (`adb/Adb*.kt`, `cpp/adb_pairing.cpp`) and the",
       "translator engine (`scripts/patches`); the font is cut down by `scripts/font.py`. The word list stays under CC BY-SA 4.0.", ""]
for key, title in SECTIONS.items():
    out += [f"## {title}", "", "| What | Licence |", "| --- | --- |"]
    out += [f"| [{r[2]}]({r[4]}) | [{r[3]}]({r[5]}) |" for r in rows if r[0] == key] + [""]
(root / "THIRD_PARTY_NOTICES.md").write_text("\n".join(out).rstrip() + "\n")
