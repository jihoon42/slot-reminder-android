#!/usr/bin/env python3
"""Generates the shared string resources from the iOS String Catalogs (docs/app-android.md §8).

    ../ios/SlotRemind/Resources/Localizable.xcstrings       the app's catalog
    ../ios/SlotRemindWidget/Localizable.xcstrings           the widget's catalog (its own bundle on iOS; one app here)
        → app/src/main/res/values/strings_shared.xml      (en, the development language)
        → app/src/main/res/values-ko/strings_shared.xml
        → app/src/main/res/values-fr/strings_shared.xml

The catalogs are the one source of the shared words: a string is changed there and this script is run again. The
generated files carry a GENERATED header and are never edited by hand. A key in both catalogs must have the same
translations in both (the widget's "Eval", "Def", "Now", "Conflict", "Evaluation", "Sign in" and "%@ · %@" are the
app's); a difference stops the script, to be settled in the catalogs.

Rules (app-android.md §8)
- id: the English key without its placeholders, lower-cased, runs of [a-z0-9] joined by `_`, cut to 40 characters;
  a leading digit gets a `_` before it; a Java or Kotlin keyword gets a `_` after it. Keys that differ only in
  punctuation collide: the shortest key (then the first in order) keeps the bare id, the others get `_` and the first
  four hex digits of the SHA-1 of their key. A key made of nothing but placeholders has no words: NAMES gives it one.
- placeholders: `%@` → `%s`, `%lld`/`%ld`/`%d` → `%d`, `%1$@` → `%1$s`; two or more arguments are always positional.
- plurals (`variations.plural`) → `<plurals>`, the categories as they are; a category the language's CLDR rules
  need that the catalog does not give (French `many`, for a million and more) is copied from `other`, since lint
  (`MissingQuantity`) otherwise fails the build.
- `' " & < > \\` and a leading `@`/`?` are escaped the Android way; a literal `%` in a string with arguments is `%%`.
- a key without a translation in ko or fr is left out of that file (Android falls back to en); a key the iOS code
  no longer uses (`extractionState: stale`) is left out everywhere.

Usage: scripts/sync-strings.py [path-to-ios-repo]     default: ../ios (sibling of this repo), or $IOS_DIR
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import subprocess
import sys
from collections import defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent.parent
CATALOGS_IN_IOS = (Path("SlotRemind/Resources/Localizable.xcstrings"), Path("SlotRemindWidget/Localizable.xcstrings"))
RES = HERE / "app/src/main/res"
FILE_NAME = "strings_shared.xml"
LANGUAGES = {"en": "values", "ko": "values-ko", "fr": "values-fr"}
MAX_ID_LENGTH = 40

# The plural categories Android lint requires per language (CLDR); a missing one is filled from `other`.
REQUIRED_QUANTITIES = {"en": ("one", "other"), "ko": ("other",), "fr": ("one", "many", "other")}

# Keys made of nothing but placeholders and punctuation (or whose one word would mislead): their ids by hand.
NAMES = {
    "%@ (%@)": "version_and_build",
    "%@ · %@": "two_apart",
    "%@ · %@ · %@": "three_apart",
    "%@ – %@": "from_to",
    "%@, %@": "what_when",
    "%@, %@, conflict": "what_when_conflict",
    "%lld × %@": "count_times_length",
    "+%lld": "plus_count",
}

# Java and Kotlin keywords: a resource named like one makes an R field no source can spell.
KEYWORDS = {
    "abstract", "as", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
    "default", "do", "double", "else", "enum", "extends", "false", "final", "finally", "float", "for", "fun", "goto",
    "if", "implements", "import", "in", "instanceof", "int", "interface", "is", "long", "native", "new", "null",
    "object", "package", "private", "protected", "public", "return", "short", "static", "strictfp", "super", "switch",
    "synchronized", "this", "throw", "throws", "transient", "true", "try", "typealias", "typeof", "val", "var",
    "void", "volatile", "when", "while",
}

# `%@`, `%lld`, `%1$@`, `%%` … and, last, a `%` that is none of those.
SPECIFIER = re.compile(r"%(?:(\d+)\$)?(@|lld|ld|d|i|u|s|f|%)|%")


def ios_commit(ios: Path) -> str:
    commit = subprocess.run(
        ["git", "-C", str(ios), "rev-parse", "HEAD"], check=True, capture_output=True, text=True
    ).stdout.strip()
    dirty = subprocess.run(
        ["git", "-C", str(ios), "diff", "--quiet", "HEAD", "--", *map(str, CATALOGS_IN_IOS)], capture_output=True
    ).returncode != 0
    return commit + ("-dirty" if dirty else "")


def slug(key: str) -> str:
    if key in NAMES:
        return NAMES[key]
    words = re.findall(r"[a-z0-9]+", SPECIFIER.sub(" ", key).lower())
    name = "_".join(words)[:MAX_ID_LENGTH].rstrip("_")
    if not name:
        sys.exit(f"sync-strings: no words to name {key!r} by — add it to NAMES")
    if name[0].isdigit():
        name = "_" + name
    if name in KEYWORDS:
        name += "_"
    return name


def assign_ids(entries: list[tuple[str, str]]) -> dict[str, str]:
    """(key, resource type) → id. Collisions within a type: the shortest key keeps the slug."""
    groups: dict[tuple[str, str], list[str]] = defaultdict(list)
    for key, kind in entries:
        groups[(kind, slug(key))].append(key)
    ids: dict[str, str] = {}
    for (kind, name), keys in groups.items():
        keys.sort(key=lambda k: (len(k), k))
        ids[keys[0]] = name
        for key in keys[1:]:
            suffix = "_" + hashlib.sha1(key.encode("utf-8")).hexdigest()[:4]
            ids[key] = name[: MAX_ID_LENGTH - len(suffix)].rstrip("_") + suffix
    return ids


def convert_placeholders(value: str) -> str:
    specifiers = [m for m in SPECIFIER.finditer(value) if m.group(2) not in (None, "%")]
    count = len(specifiers)
    positional = count >= 2
    index = 0

    def replace(match: re.Match[str]) -> str:
        nonlocal index
        position, kind = match.group(1), match.group(2)
        if kind is None or kind == "%":
            # A `%` on its own: literal when the string takes no arguments, `%%` when it is formatted.
            return "%%" if count else "%"
        index += 1
        conversion = "s" if kind in ("@", "s") else "f" if kind == "f" else "d"
        if position:
            return f"%{position}${conversion}"
        if positional:
            return f"%{index}${conversion}"
        return f"%{conversion}"

    return SPECIFIER.sub(replace, value)


def escape(value: str) -> str:
    text = value.replace("\\", "\\\\")
    text = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    text = text.replace("'", "\\'").replace('"', '\\"')
    text = text.replace("\n", "\\n").replace("\t", "\\t")
    if text[:1] in ("@", "?"):
        text = "\\" + text
    if text != text.strip():
        text = f'"{text}"'
    return text


def comment(text: str) -> str:
    return " ".join(text.split()).replace("--", "- -")


def localized(entry: dict, language: str, key: str):
    """The string or the plural variations in `language`, or None when the catalog has no translation."""
    localization = entry.get("localizations", {}).get(language)
    if localization is None:
        return key if language == "en" else None
    if "variations" in localization:
        plural = localization["variations"].get("plural", {})
        return {quantity: unit["stringUnit"]["value"] for quantity, unit in plural.items()}
    unit = localization.get("stringUnit")
    if unit is None:
        return key if language == "en" else None
    if language != "en" and unit.get("state") not in ("translated", "needs_review"):
        return None
    return unit["value"]


def load_catalogs(ios: Path) -> dict[str, dict]:
    """The live entries of both catalogs as one map. A key in both must be translated the same in both."""
    strings: dict[str, dict] = {}
    for relative in CATALOGS_IN_IOS:
        catalog_path = ios / relative
        if not catalog_path.is_file():
            sys.exit(f"sync-strings: {catalog_path} not found — pass the iOS repo path as the first argument")
        catalog = json.loads(catalog_path.read_text(encoding="utf-8"))
        if catalog.get("sourceLanguage") != "en":
            sys.exit(f"sync-strings: the source language of {relative} is expected to be en")
        for key, entry in catalog["strings"].items():
            if entry.get("extractionState") == "stale":
                continue
            earlier = strings.get(key)
            if earlier is None:
                strings[key] = entry
            elif earlier.get("localizations") != entry.get("localizations"):
                sys.exit(f"sync-strings: {key!r} is translated differently in {relative} and the app's catalog")
    return strings


def main() -> None:
    ios = Path(os.environ.get("IOS_DIR") or (sys.argv[1] if len(sys.argv) > 1 else HERE.parent / "ios")).resolve()
    strings = load_catalogs(ios)

    def kind_of(key: str) -> str:
        en = strings[key].get("localizations", {}).get("en", {})
        return "plurals" if "variations" in en else "string"

    ids = assign_ids([(key, kind_of(key)) for key in strings])
    commit = ios_commit(ios)
    header = (
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
        "<!--\n"
        "    GENERATED by scripts/sync-strings.py from the iOS String Catalog — do not edit.\n"
        f"    Source: {' + '.join(map(str, CATALOGS_IN_IOS))} at iOS commit {commit}.\n"
        "    Change a string in the catalog and run the script again (docs/app-android.md §8).\n"
        "-->\n"
    )
    counts = {}
    for language, folder in LANGUAGES.items():
        lines = [header]
        ignore = "UnusedResources,MissingTranslation" if language == "en" else "UnusedResources"
        lines.append(f'<resources xmlns:tools="http://schemas.android.com/tools" tools:ignore="{ignore}">\n')
        written = 0
        for key in sorted(strings, key=lambda k: (ids[k], k)):
            value = localized(strings[key], language, key)
            if value is None:
                continue
            entry = strings[key]
            note = comment(entry.get("comment", ""))
            lines.append(f"    <!-- {comment(json.dumps(key, ensure_ascii=False))}" + (f" — {note}" if note else "") + " -->\n")
            if isinstance(value, dict):
                forms = dict(value)
                for quantity in REQUIRED_QUANTITIES.get(language, ()):
                    forms.setdefault(quantity, forms["other"])
                lines.append(f'    <plurals name="{ids[key]}">\n')
                for quantity in ("zero", "one", "two", "few", "many", "other"):
                    if quantity in forms:
                        text = escape(convert_placeholders(forms[quantity]))
                        lines.append(f'        <item quantity="{quantity}">{text}</item>\n')
                lines.append("    </plurals>\n")
            else:
                text = escape(convert_placeholders(value))
                lines.append(f'    <string name="{ids[key]}">{text}</string>\n')
            written += 1
        lines.append("</resources>\n")
        target = RES / folder / FILE_NAME
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text("".join(lines), encoding="utf-8")
        counts[folder] = written
    summary = ", ".join(f"{folder}: {count}" for folder, count in counts.items())
    print(f"sync-strings: wrote {FILE_NAME} from iOS commit {commit} ({summary})")


if __name__ == "__main__":
    main()
