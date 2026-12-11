#!/usr/bin/env python3
"""Imports VS Code's default file icon theme (Seti) into the app.

Usage: import_seti_icons.py THEME_SETI_DIR

THEME_SETI_DIR is vscode/extensions/theme-seti (with icons/seti.woff and
icons/vs-seti-icon-theme.json). Writes:

  app/src/main/res/font/seti.ttf              the icon font (Android cannot load WOFF)
  app/src/main/assets/seti/icon-theme.json    which icon and color each file gets

Needs fontTools (pip install fonttools).
"""
import json
import os
import sys

from fontTools.ttLib import TTFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def char_code(font_character):
    # "\\E050" -> 0xE050
    return int(font_character.lstrip("\\"), 16)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    src = os.path.join(sys.argv[1], "icons")
    font = TTFont(os.path.join(src, "seti.woff"))
    font.flavor = None
    font_out = os.path.join(ROOT, "app/src/main/res/font/seti.ttf")
    font.save(font_out)

    with open(os.path.join(src, "vs-seti-icon-theme.json"), encoding="utf-8") as f:
        theme = json.load(f)
    definitions = {
        name: [char_code(d["fontCharacter"]), d.get("fontColor", "")]
        for name, d in theme["iconDefinitions"].items()
        if "fontCharacter" in d
    }

    def maps(section):
        return {
            "file": section.get("file"),
            "fileExtensions": section.get("fileExtensions", {}),
            "fileNames": section.get("fileNames", {}),
            "languageIds": section.get("languageIds", {}),
        }

    out = {
        "source": "microsoft/vscode extensions/theme-seti (Seti UI, MIT)",
        "definitions": definitions,
        "dark": maps(theme),
        "light": maps(theme.get("light", {})),
    }
    assets = os.path.join(ROOT, "app/src/main/assets/seti")
    os.makedirs(assets, exist_ok=True)
    with open(os.path.join(assets, "icon-theme.json"), "w", encoding="utf-8") as f:
        json.dump(out, f, separators=(",", ":"), sort_keys=True)
    print("wrote", font_out, "and", len(definitions), "icon definitions")


if __name__ == "__main__":
    main()
