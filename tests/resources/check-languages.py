"""Check that both languages say the same things and that no text used by the code is missing."""
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
SOURCES = ROOT / "src/main"
LANGUAGES = ("zh_cn", "en_us")
PLACEHOLDER = re.compile(r"%(?:(\d+)\$)?[sd]")
LITERAL = re.compile(r'"((?:contactquests|ftbquests)\.[a-z0-9_.]+)"')
# `config.addInt(...).setNameKey("...")` is a field; `group.setNameKey("...")` only names a group.
FIELD = re.compile(r'(?<!\w)\.setNameKey\("([^"]+)"\)')
# The values of an enum are added to this name at run time.
ENUM = re.compile(r'baseNameKey\("([^"]+)"\)')
# Texts of FTB Quests, names that pack authors add themselves, and file names.
OTHER = re.compile(r"^(?:ftbquests\.(?!(?:task|reward)\.(?:contactquests|parcel|postcard|red_packet))|contactquests\.(?:tag\.$|d\.ts$|mixins))")


def placeholders(text):
    """`%s %s` and `%2$s %1$s` need the same two values."""
    found = [match.group(1) for match in PLACEHOLDER.finditer(text.replace("%%", ""))]
    return sorted({int(index) for index in found if index} | set(range(1, sum(index is None for index in found) + 1)))


def check(texts, sources):
    problems = []
    keys = set().union(*texts.values())
    for key in sorted(keys):
        missing = [language for language in LANGUAGES if not texts[language].get(key, "").strip()]
        if missing:
            problems.append(f"{key}: no text in {', '.join(missing)}")
        elif len({tuple(placeholders(texts[language][key])) for language in LANGUAGES}) > 1:
            problems.append(f"{key}: the languages use different placeholders")
    for path, source in sources.items():
        for key in sorted(set(FIELD.findall(source))):
            if key in keys and key + ".tooltip" not in keys:
                problems.append(f"{key}: the editor field in {path} has no .tooltip")
        enums = {key + "." for key in ENUM.findall(source)}
        for key in sorted(set(LITERAL.findall(ENUM.sub("", source))) | enums):
            # "contactquests.mail.state." and similar are completed at run time.
            used = key in keys or key.endswith(".") and any(known.startswith(key) for known in keys)
            if not used and not OTHER.match(key):
                problems.append(f"{key}: used in {path} but has no text")
    return problems


def main():
    texts = {language: json.loads((SOURCES / f"resources/assets/contactquests/lang/{language}.json").read_text(encoding="utf-8")) for language in LANGUAGES}
    sources = {path.relative_to(ROOT).as_posix(): path.read_text(encoding="utf-8") for pattern in ("*.kt", "*.java") for path in sorted(SOURCES.rglob(pattern))}
    problems = check(texts, sources)
    print("\n".join(problems) if problems else f"{len(texts['en_us'])} texts in {len(LANGUAGES)} languages: nothing missing")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
