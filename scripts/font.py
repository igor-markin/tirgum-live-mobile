#!/usr/bin/env python3
"""Cuts Inter (OFL) down to the letters and weights the app shows: `font.py Inter[opsz,wght].ttf app/src/main/res/font/inter.ttf`. Needs fonttools."""
import io, sys
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

font = instancer.instantiateVariableFont(TTFont(sys.argv[1]), {"opsz": 20, "wght": (400, 700)})
whole = io.BytesIO()
font.save(whole)
font = TTFont(io.BytesIO(whole.getvalue()))
o = subset.Options()
o.name_IDs, o.name_languages = ["*"], ["*"]  # the copyright and the licence stay inside the file
o.layout_features = ["kern", "mark", "mkmk", "ccmp", "locl", "calt", "tnum", "case"]
o.notdef_outline = True
s = subset.Subsetter(o)
s.populate(unicodes=[*range(0x20, 0x7F), *range(0xA0, 0x180), *range(0x400, 0x530), *range(0x2010, 0x2028), 0x202F, 0x2030, 0x2032, 0x2033,
                     0x2039, 0x203A, 0x20AA, 0x20AC, 0x20BD, 0x2116, 0x2122, 0x2212, 0x2248, 0x2264, 0x2265, *range(0x2190, 0x2194), 0x2713, 0x22EF])
s.subset(font)
font.save(sys.argv[2])
