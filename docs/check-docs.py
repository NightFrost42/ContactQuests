"""Check the wiki pages and the README: links, pictures, JSON, commands, templates and the reference tables."""
import json
from pathlib import Path
import re
import subprocess
import sys
import urllib.parse

ROOT = Path(__file__).resolve().parents[1]
WIKI = ROOT / "docs/wiki"
RESOURCES = ROOT / "src/main/resources/contactquests"
OWN_WIKI = "https://github.com/NightFrost42/ContactQuests/wiki"
# Pages in one language, and what the other language calls them.
PAIRS = {
    "玩家指南": "Player-Guide", "第一个邮寄任务": "First-Mail-Quest", "任务与奖励": "Tasks-and-Rewards",
    "标签互斥与分支": "Tags-and-Branches", "NPC回信与寄错处理": "NPC-Replies", "模板与导入导出": "Templates-and-Import",
    "轮换订单": "Rotating-Orders",
    "第一个脚本": "First-Script", "批量任务": "Batch-Quests", "七个示例": "Seven-Examples", "接口与事件速查": "Script-Reference",
    "配置文件": "Configuration", "AI-NPC设置": "AI-NPC", "命令与排错": "Commands-and-Troubleshooting",
    "常见问题": "FAQ", "版本差别": "Version-Differences", "自动化与机械动力": "Automation-and-Create",
}


def outside_code(text):
    return re.sub(r"```.*?```", "", text, flags=re.S)


def anchor(heading):
    """The way GitHub names a heading."""
    heading = re.sub(r"\[([^]]*)\]\([^)]*\)", r"\1", heading).replace("`", "").strip().lower()
    return re.sub(r"[^\w\- ]", "", heading).replace(" ", "-")


def anchors(text):
    return {anchor(line) for line in re.findall(r"^#+ (.+)$", outside_code(text), re.M)}


def code_blocks(text, language):
    return re.findall(rf"^```{language}\n(.*?)^```", text, re.S | re.M)


def main():
    problems = []
    pages = {path.stem: path.read_text(encoding="utf-8") for path in WIKI.glob("*.md")}
    sources = "\n".join(path.read_text(encoding="utf-8") for path in (ROOT / "src/main/kotlin").rglob("*.kt"))
    documents = {**pages, "README": (ROOT / "README.md").read_text(encoding="utf-8"),
                 "platform description": (ROOT / "docs/platform/description.md").read_text(encoding="utf-8")}

    for name, text in documents.items():
        for target in re.findall(r"\]\(([^)\s]+)\)", outside_code(text)):
            if target.startswith(OWN_WIKI + "/"):
                target = "./" + urllib.parse.unquote(target[len(OWN_WIKI) + 1:])
            elif target.startswith("https://"):
                continue
            page, _, part = target.partition("#")
            if page.startswith("images/"):
                if not (WIKI / page).is_file():
                    problems.append(f"{name}: there is no picture {page}")
                continue
            if name == "README" and page and not page.startswith("./"):
                if not (ROOT / page).exists():
                    problems.append(f"{name}: there is no file {page}")
                continue
            if page and not page.startswith("./"):
                problems.append(f"{name}: write links to pages as ./{page}")
            linked = text if not page else pages.get(page.removeprefix("./"))
            if linked is None:
                problems.append(f"{name}: there is no page {page}")
            elif part and part not in anchors(linked):
                problems.append(f"{name}: {target} has no such heading")
        for block in code_blocks(text, "json"):
            try:
                json.loads(block)
            except ValueError as error:
                problems.append(f"{name}: JSON example cannot be read: {error}")
        for command in re.findall(r"/contactquests ([a-zA-Z_ ]+)", text):
            for word in command.split():
                if f'literal("{word}")' not in sources:
                    break
            else:
                continue
            known = [word for word in command.split() if f'literal("{word}")' in sources]
            if not known or known == ["admin"]:
                problems.append(f"{name}: there is no command /contactquests {command.strip()}")

    for chinese, english in PAIRS.items():
        if chinese not in pages or english not in pages:
            problems.append(f"{chinese} / {english}: a page is missing")
            continue
        for page in (chinese, english):
            for index in ("Home", "_Sidebar"):
                if f"](./{page})" not in pages[index]:
                    problems.append(f"{index}: no link to {page}")
        counts = [[len(re.findall(pattern, pages[page], re.M)) for pattern in (r"^#+ ", r"^\|", r"^```", r"^!\[")] for page in (chinese, english)]
        if counts[0] != counts[1]:
            problems.append(f"{chinese} / {english}: different headings, table rows, examples or pictures {counts}")

    for page in ("模板与导入导出", "Templates-and-Import"):
        for path in (RESOURCES / "quest_templates").glob("*.json"):
            required = [key for key, value in json.loads(path.read_text(encoding="utf-8"))["parameters"].items() if value is None]
            row = re.search(rf"^\| `{path.stem}` \|.*\| (.+) \|$", pages.get(page, ""), re.M)
            if not row or re.findall(r"`(\w+)`", row.group(1)) != [key for key in required if key != "key"]:
                problems.append(f"{page}: the row of {path.stem} does not match its required parameters {required}")
    for page in ("七个示例", "Seven-Examples"):
        text = pages.get(page, "")
        scripts = {path.name: path.read_text(encoding="utf-8") for path in (RESOURCES / "kubejs/contactquests").glob("*.js")}
        if sorted(re.findall(r"^\| `(\w+\.js)`", text, re.M)) != sorted(scripts):
            problems.append(f"{page}: the list of examples is not complete")
        for setting in set(re.findall(r"`([A-Z]+(?:_[A-Z]+)*)`", text)):
            if not any(f"const {setting} =" in script for script in scripts.values()):
                problems.append(f"{page}: no example has the setting {setting}")
        for block in code_blocks(text, "js"):
            if not any(block.strip() in script for script in scripts.values()):
                problems.append(f"{page}: this is not in any example: {block.strip()}")

    reference = subprocess.run([sys.executable, str(ROOT / "docs/build-reference.py"), "--check"], capture_output=True, text=True, encoding="utf-8")
    if reference.returncode:
        problems.append((reference.stderr or reference.stdout).strip())
    print("\n".join(problems) if problems else f"{len(documents)} pages: nothing wrong")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
