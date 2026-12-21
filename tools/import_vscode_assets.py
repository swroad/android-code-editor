#!/usr/bin/env python3
"""Copy TextMate grammars, language configurations and themes from a VS Code
checkout into app/src/main/assets/textmate.

Usage: tools/import_vscode_assets.py <path-to-vscode-checkout>

VS Code themes use "include" to inherit from a base theme. Sora Editor does not
resolve includes, so each theme is flattened here: base colors are overridden by
the child theme and token rules are concatenated (later rules win).
"""
import json
import os
import re
import shutil
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "textmate")

# (language id, grammar file relative to extensions/, scope, language-configuration, embedded languages)
LANGUAGES = [
    ("python", "python/syntaxes/MagicPython.tmLanguage.json", "source.python", "python/language-configuration.json", None),
    ("regexp-python", "python/syntaxes/MagicRegExp.tmLanguage.json", "source.regexp.python", None, None),
    ("c", "cpp/syntaxes/c.tmLanguage.json", "source.c", "cpp/language-configuration.json", None),
    ("cpp", "cpp/syntaxes/cpp.tmLanguage.json", "source.cpp", "cpp/language-configuration.json", None),
    ("cpp-macro", "cpp/syntaxes/cpp.embedded.macro.tmLanguage.json", "source.cpp.embedded.macro", None, None),
    ("java", "java/syntaxes/java.tmLanguage.json", "source.java", "java/language-configuration.json", None),
    ("javascript", "javascript/syntaxes/JavaScript.tmLanguage.json", "source.js", "javascript/javascript-language-configuration.json", None),
    ("regexp-js", "javascript/syntaxes/Regular Expressions (JavaScript).tmLanguage", "source.js.regexp", None, None),
    ("html", "html/syntaxes/html.tmLanguage.json", "text.html.basic", "html/language-configuration.json",
     {"source.css": "css", "source.js": "javascript", "source.json": "json", "source.python": "python"}),
    ("css", "css/syntaxes/css.tmLanguage.json", "source.css", "css/language-configuration.json", None),
    ("json", "json/syntaxes/JSON.tmLanguage.json", "source.json", "json/language-configuration.json", None),
    ("markdown", "markdown-basics/syntaxes/markdown.tmLanguage.json", "text.html.markdown", "markdown-basics/language-configuration.json",
     {"meta.embedded.block.html": "html", "source.js": "javascript", "source.css": "css", "meta.embedded.block.python": "python",
      "meta.embedded.block.java": "java", "meta.embedded.block.c": "c", "meta.embedded.block.json": "json"}),
    ("shell", "shellscript/syntaxes/shell-unix-bash.tmLanguage.json", "source.shell", "shellscript/language-configuration.json", None),
]

# Languages VS Code does not ship: (language id, grammar and configuration in tools/extra-languages/, scope).
EXTRA_LANGUAGES = [
    # From fwcd/vscode-kotlin (MIT), see licenses/vscode-kotlin-MIT.txt.
    ("kotlin", "kotlin/kotlin.tmLanguage.json", "source.kotlin", "kotlin/language-configuration.json"),
]

THEMES = {
    # output id: (theme file, display name)
    "dark_modern": ("dark_modern.json", "Dark Modern"),
    "dark_plus": ("dark_plus.json", "Dark+"),
    "dark_2026": ("2026-dark.json", "Dark 2026"),
    "light_modern": ("light_modern.json", "Light Modern"),
    "light_plus": ("light_plus.json", "Light+"),
    "light_2026": ("2026-light.json", "Light 2026"),
}


def load_jsonc(path):
    with open(path, encoding="utf-8") as f:
        text = f.read()
    # Strip // and /* */ comments that are not inside strings, then trailing commas.
    out, i, n, in_str = [], 0, len(text), False
    while i < n:
        c = text[i]
        if in_str:
            out.append(c)
            if c == "\\" and i + 1 < n:
                out.append(text[i + 1]); i += 2; continue
            if c == '"':
                in_str = False
            i += 1; continue
        if c == '"':
            in_str = True; out.append(c); i += 1; continue
        if text.startswith("//", i):
            j = text.find("\n", i); i = n if j < 0 else j; continue
        if text.startswith("/*", i):
            j = text.find("*/", i + 2); i = n if j < 0 else j + 2; continue
        out.append(c); i += 1
    cleaned = re.sub(r",(\s*[}\]])", r"\1", "".join(out))
    return json.loads(cleaned)


def pair_open(pair):
    return pair[0] if isinstance(pair, list) else pair.get("open")


def fix_language_configuration(cfg):
    """Sora Editor stores autoClosingPairs and surroundingPairs under the same key (the opening
    text), so a surrounding pair replaces the auto-closing pair with the same opening and brackets
    are then only closed when text is selected. Keep only surrounding pairs that do not collide."""
    closing = {pair_open(p) for p in cfg.get("autoClosingPairs", [])}
    if "surroundingPairs" in cfg:
        cfg["surroundingPairs"] = [p for p in cfg["surroundingPairs"] if pair_open(p) not in closing]
    return cfg


def flatten_theme(path):
    data = load_jsonc(path)
    base = {"colors": {}, "tokenColors": [], "semanticTokenColors": {}}
    inc = data.get("include")
    if inc:
        base = flatten_theme(os.path.join(os.path.dirname(path), inc))
    colors = dict(base.get("colors", {}))
    colors.update(data.get("colors", {}))
    tokens = list(base.get("tokenColors", [])) + list(data.get("tokenColors", []))
    return {"name": data.get("name"), "type": data.get("type", base.get("type")), "colors": colors, "tokenColors": tokens}


def import_extra_languages():
    extra = os.path.join(ROOT, "tools", "extra-languages")
    entries = []
    for lang_id, grammar, scope, config in EXTRA_LANGUAGES:
        lang_dir = os.path.join(OUT, lang_id)
        os.makedirs(lang_dir, exist_ok=True)
        dst_name = os.path.basename(grammar)
        shutil.copyfile(os.path.join(extra, grammar), os.path.join(lang_dir, dst_name))
        cfg = fix_language_configuration(load_jsonc(os.path.join(extra, config)))
        with open(os.path.join(lang_dir, "language-configuration.json"), "w", encoding="utf-8") as f:
            json.dump(cfg, f, ensure_ascii=False, indent=1)
        entries.append({
            "grammar": f"textmate/{lang_id}/{dst_name}",
            "name": lang_id,
            "scopeName": scope,
            "languageConfiguration": f"textmate/{lang_id}/language-configuration.json",
        })
    return entries


def main():
    if len(sys.argv) != 2:
        print(__doc__); sys.exit(1)
    ext = os.path.join(sys.argv[1], "extensions")
    if os.path.isdir(OUT):
        shutil.rmtree(OUT)
    os.makedirs(OUT)
    entries = []
    for lang_id, grammar, scope, config, embedded in LANGUAGES:
        lang_dir = os.path.join(OUT, lang_id)
        os.makedirs(lang_dir, exist_ok=True)
        src = os.path.join(ext, grammar)
        dst_name = os.path.basename(grammar).replace(" ", "_")
        shutil.copy(src, os.path.join(lang_dir, dst_name))
        entry = {"grammar": f"textmate/{lang_id}/{dst_name}", "name": lang_id, "scopeName": scope}
        if config:
            cfg = fix_language_configuration(load_jsonc(os.path.join(ext, config)))
            with open(os.path.join(lang_dir, "language-configuration.json"), "w", encoding="utf-8") as f:
                json.dump(cfg, f, ensure_ascii=False, indent=1)
            entry["languageConfiguration"] = f"textmate/{lang_id}/language-configuration.json"
        if embedded:
            entry["embeddedLanguages"] = embedded
        entries.append(entry)
    entries += import_extra_languages()
    with open(os.path.join(OUT, "languages.json"), "w", encoding="utf-8") as f:
        json.dump({"languages": entries}, f, ensure_ascii=False, indent=1)

    theme_dir = os.path.join(OUT, "themes")
    os.makedirs(theme_dir)
    themes_src = os.path.join(ext, "theme-defaults", "themes")
    for out_id, (fname, display) in THEMES.items():
        theme = flatten_theme(os.path.join(themes_src, fname))
        theme["name"] = display
        if not theme.get("type"):
            theme["type"] = "light" if out_id.startswith("light") else "dark"
        with open(os.path.join(theme_dir, out_id + ".json"), "w", encoding="utf-8") as f:
            json.dump(theme, f, ensure_ascii=False, indent=1)
    license_file = os.path.join(sys.argv[1], "LICENSE.txt")
    if os.path.exists(license_file):
        shutil.copy(license_file, os.path.join(OUT, "LICENSE-vscode.txt"))
    print("imported", len(entries), "grammars and", len(THEMES), "themes into", OUT)


if __name__ == "__main__":
    main()
