"""Builds the script reference pages of the wiki from the type declarations.

The declarations are checked against the code by the game tests, so pages built from them cannot name a
setting that does not exist. Run without arguments to write the pages, or with --check to compare only.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DECLARATIONS = ROOT / "src/main/resources/contactquests/kubejs/contactquests/contactquests.d.ts"
WIKI = ROOT / "docs/wiki"
PAGES = {"zh": ("reference.zh.md", "接口与事件速查.md"), "en": ("reference.en.md", "Script-Reference.md")}

# Names that explain themselves in the editor but still need a word in a table.
PLAIN = {
    "icon": ("图标", "Icon"),
    "shape": ("图标的形状", "Shape of the icon"),
    "progressionMode": ("推进方式", "How quests progress"),
    "npc": ("收件人或寄件人的名字", "Name of the recipient or sender"),
    "item": ("物品", "The item"),
    "count": ("数量", "Amount"),
    "value": ("数值", "Amount needed"),
    "dimension": ("维度，例如 `minecraft:the_nether`", "Dimension such as `minecraft:the_nether`"),
    "stage": ("游戏阶段的名字", "Name of the stage"),
    "x": ("横向位置", "Horizontal position"),
    "y": ("纵向位置", "Vertical position"),
    "observationType": ("目标是哪一类", "Kind of the target"),
    "interactionType": ("目标是哪一类", "Kind of the target"),
    "xp": ("多少经验点", "Experience points"),
    "xpLevels": ("多少级", "Levels"),
    "advancement": ("进度 ID", "ID of the advancement"),
    "criterion": ("只给其中一个条件", "Only this criterion"),
    "description": ("提示的内容", "Text of the popup"),
    "amount": ("数量", "Amount"),
    "title": ("标题", "Title"),
    "tags": ("FTB Quests 的标签", "Tags of FTB Quests"),
    "filename": ("文件名", "File name"),
    "hide_tooltip": ("不显示里面有什么", "Do not list the contents"),
    "use_title": ("显示奖励表的标题", "Show the title of the table"),
    "loot_table_id": ("改用这个战利品表", "Loot table to use"),
    "loot_crate": ("战利品箱的设置", "Settings of the loot crate"),
    "isPostcard": ("是不是明信片", "Whether it is a postcard"),
    "teamId": ("队伍的 ID", "ID of the team"),
    "player": ("玩家，可能为 `null`", "The player, possibly `null`"),
    "before": ("之前的状态", "State before the change"),
    "after": ("之后的状态", "State after the change"),
    "cause": ("变化的原因", "What caused it"),
    "kind": ("是哪一种变化", "Kind of the change"),
    "getMailType": ("邮件的种类", "Kind of the mail"),
    "getRedPacketBlessing": ("红包上的祝福语", "Blessing on a red packet"),
    "getPostcardText": ("明信片的内容", "Words on a postcard"),
    "getPostcardStyle": ("明信片的样式", "Style of a postcard"),
    "listChapters": ("全部章节", "All chapters"),
    "listQuests": ("一章里的全部任务", "All quests of a chapter"),
    "listTasks": ("一个任务的全部子任务", "All tasks of a quest"),
    "listRewards": ("一个任务的全部奖励", "All rewards of a quest"),
    "deleteChapter": ("删除章节", "Deletes a chapter"),
    "deleteQuest": ("删除任务", "Deletes a quest"),
    "deleteTask": ("删除子任务", "Deletes a task"),
    "deleteReward": ("删除奖励", "Deletes a reward"),
    "removeTag": ("移除标签", "Removes a tag"),
    "hasTag": ("是否有这个标签", "Whether the team has the tag"),
    "getTags": ("全部标签", "All tags of the team"),
    "unforceQuest": ("取消强制开放", "Undoes `forceQuest`"),
    "unblockQuest": ("取消锁定", "Undoes `blockQuest`"),
    "removeNpcConfig": ("取消登记收件人", "Removes a registered recipient"),
    "updateNpcDeliveryTime": ("改送信时间", "Changes the delivery time"),
    "setNpcStash": ("换成这些物品", "Replaces them"),
    "addToNpcStash": ("再放进一些", "Adds more"),
    "itemStacks": ("寄来的物品", "The mailed items"),
    "clearNpcStash": ("清空", "Removes them all"),
}
TYPES = {
    "string": ("文字", "text"), "number": ("数字", "number"), "boolean": ("`true` / `false`", "`true` / `false`"),
    "Text": ("文字", "text"), "Lines": ("一行或多行文字", "one or more lines"), "Locale": ("语言代码", "language code"),
    "ItemValue": ("物品", "item"), "Key": ("键名", "key"), "Key[]": ("键名列表", "list of keys"),
    "string[]": ("文字列表", "list of texts"), "Shape": ("见[形状](#形状)", "see [shapes](#shapes)"),
    "OrDefault": ("`true` / `false` / `'DEFAULT'`",) * 2,
    "ProgressionMode": ("`'default'` / `'linear'` / `'flexible'`",) * 2,
    "RewardTable": ("奖励表", "reward table"), "TableEntry[]": ("奖励列表", "list of rewards"),
    "Task[]": ("子任务列表", "list of tasks"), "Reward[]": ("奖励列表", "list of rewards"),
    "[number, number, number]": ("`[x, y, z]`",) * 2, "string | object": ("流体", "fluid"), "object": ("对象", "object"),
    "JavaList<any>": ("物品列表", "list of items"), "JavaList<string>": ("文字列表", "list of texts"),
    "string | null": ("文字或 `null`", "text or `null`"), "any": ("对象", "object"),
    "ItemStacks": ("物品列表", "list of items"),
}


def split_languages(comment):
    """A comment is either `中文 / English` on one line, or paragraphs, the Chinese ones first."""
    lines = [re.sub(r"^\s*\*? ?", "", line).rstrip() for line in comment.strip("/* \n").splitlines()]
    text = " ".join(line for line in lines if line).strip()
    if " / " in text and "" not in lines[1:-1]:
        chinese, english = text.split(" / ", 1) if len(lines) == 1 else (None, None)
        if english:
            return chinese.strip(), english.strip()
    chinese = [line for line in lines if re.search(r"[一-鿿]", line)]
    english = [line for line in lines if line and not re.search(r"[一-鿿]", line)]
    return "".join(chinese), " ".join(english)


class Declarations:
    COMMENT = r"(?P<doc>/\*\*(?:(?!\*/)[\s\S])*?\*/)"

    def __init__(self, text):
        self.text = text
        self.interfaces, self.docs = {}, {}
        comment = None
        heading = r"^  interface (?P<name>\w+)(?:<\w+>)?(?: extends (?P<parents>[^{\n]+?))? \{(?P<empty>\}?)$"
        for match in re.finditer(rf"^  {self.COMMENT}$|{heading}|^  type ", text, re.M):
            if match["doc"]:
                comment = split_languages(match["doc"])
                continue
            if match["name"]:
                body = "" if match["empty"] else text[match.end():text.index("\n  }", match.end()) + 1]
                parents = [parent.strip() for parent in (match["parents"] or "").split(",") if parent.strip()]
                self.interfaces[match["name"]] = (parents, self.members(body))
                self.docs[match["name"]] = comment or ("", "")
            comment = None

    def members(self, body):
        found, comment = [], None
        member = r"^    (?:readonly )?(?P<name>\w+)(?P<optional>\??)(?P<args>(?:<[^(\n]*>)?\([^\n]*\))?: (?P<kind>[^\n]+)$"
        for match in re.finditer(rf"{self.COMMENT}|{member}", body, re.M):
            if match["doc"]:
                comment = split_languages(match["doc"])
            else:
                found.append((match["name"], comment, match["optional"], match["args"], match["kind"].strip()))
                comment = None
        return found

    def functions(self, namespace):
        body = re.search(rf"^declare namespace {namespace} \{{(.*?)^\}}", self.text, re.S | re.M).group(1)
        sections, comment = [], None
        function = r"^  function (?P<name>\w+)(?:<[^(\n]*>)?\((?P<args>[^\n]*)\): (?P<kind>[^\n]+)$"
        for match in re.finditer(rf"^  // -+ (?P<head>[^\n]+?) -+$|{self.COMMENT}|{function}", body, re.M):
            if match["head"]:
                sections.append([])
            elif match["doc"]:
                comment = split_languages(match["doc"])
            else:
                entry = (match["name"], comment, self.arguments(match["args"]))
                known = [index for index, other in enumerate(sections[-1]) if other[0] == entry[0]]
                # Of several ways to call one function the first is the common one.
                if not known:
                    sections[-1].append(entry)
                elif entry[0] == "setTriggerCount":
                    sections[-1].append((entry[0], ("没有玩家对象时，用 UUID", "With a UUID, without a player"), entry[2]))
                comment = None
        return sections

    @staticmethod
    def arguments(text):
        depth, current, parts = 0, "", []
        for index, char in enumerate(text):
            if char in "([{<":
                depth += 1
            elif char in ")]}" or char == ">" and text[index - 1] != "=":
                depth -= 1
            if char == "," and depth == 0:
                parts.append(current)
                current = ""
            else:
                current += char
        parts.append(current)
        names = []
        for part in parts:
            if part.strip():
                name = part.split(":", 1)[0].strip()
                names.append(name[:-1] + "?" if name.endswith("?") else name)
        return names


class Page:
    def __init__(self, declarations, language):
        self.source, self.index = declarations, 0 if language == "zh" else 1
        self.used = set()

    def pick(self, pair):
        return pair[self.index]

    def kind(self, text):
        text = text.replace("T.", "")
        if text in TYPES:
            return TYPES[text][self.index]
        options = re.findall(r"'([^']+)'", text)
        if options and re.fullmatch(r"('[^']+'( \| )?)+", text):
            return " / ".join(f"`'{option}'`" for option in options)
        if text.startswith("{"):
            return self.pick(("见说明", "see description"))
        raise SystemExit(f"No wording for the type {text!r}")

    def describe(self, name, comment):
        if comment and comment[self.index]:
            return self.sentence(comment[self.index])
        if name in PLAIN:
            return self.sentence(PLAIN[name][self.index])
        raise SystemExit(f"{name} has no description")

    @staticmethod
    def sentence(text):
        return re.sub(r"[。.]$", "", text).replace("|", "\\|")

    def fields(self, name):
        return self.source.interfaces[name][1]

    def table(self, *names, skip=()):
        self.used.update(names)
        rows = [self.pick(("| 字段 | 可以写 | 说明 |", "| Field | Value | Meaning |")), "| --- | --- | --- |"]
        for name in names:
            for field, comment, optional, arguments, kind in self.fields(name):
                if field in skip or arguments:
                    continue
                rows.append(f"| `{field}` | {self.kind(kind)} | {self.describe(field, comment)} |")
        return "\n".join(rows)

    def types(self, registry, skip=()):
        """One row for each type, with the settings only that type has."""
        self.used.add(registry)
        shared = {"Entry", "TaskEntry", "RewardEntry", "MailTask", "MailReward"}
        rows = [self.pick(("| `type` | 作用 | 专用字段 |", "| `type` | Purpose | Its own fields |")), "| --- | --- | --- |"]
        for type_name, _, _, _, interface in self.fields(registry):
            if type_name in skip:
                continue
            self.used.add(interface)
            own, parents = [], [interface]
            while parents:
                current = parents.pop(0)
                if current in shared:
                    continue
                if current in MENTIONED:
                    own += [f"`{field[0]}`" for field in self.fields(current)]
                    continue
                self.used.add(current)
                inherited, members = self.source.interfaces[current]
                for field, comment, _, _, kind in members:
                    own.append(f"`{field}` {self.describe(field, comment)}")
                parents += inherited
            purpose = self.sentence(self.source.docs[interface][self.index])
            rows.append(f"| `{type_name}` | {purpose} | {self.pick(('；', '; ')).join(own) or self.pick(('无', 'none'))} |")
        return "\n".join(rows)

    def functions(self, namespace, number, prefix):
        functions = self.source.functions(namespace)[number]
        rows = [self.pick(("| 写法 | 说明 |", "| Call | Meaning |")), "| --- | --- |"]
        for name, comment, arguments in functions:
            if name.startswith("edit"):
                if not name.endswith("Saved"):
                    continue
                description = self.pick(("改", "Changes ")) + EDITS[re.sub("Saved$", "", name)][self.index]
            else:
                description = self.describe(name, comment)
            rows.append(f"| `{prefix}{name}({', '.join(arguments)})` | {description} |")
        return "\n".join(rows)

    def methods(self, name):
        self.used.add(name)
        rows = [self.pick(("| 写法 | 说明 |", "| Call | Meaning |")), "| --- | --- |"]
        seen = set()
        for method, comment, _, arguments, _ in self.fields(name):
            if method in seen or method == "toString":
                continue
            seen.add(method)
            call = f"{method}({', '.join(Declarations.arguments(arguments[arguments.index('(') + 1:-1]))})" if arguments else method
            rows.append(f"| `{call}` | {self.describe(method, comment)} |")
        return "\n".join(rows)

    def build(self, template):
        def fill(match):
            command, *arguments = match.group(1).split()
            skip = tuple(argument[1:] for argument in arguments if argument.startswith("-"))
            names = [argument for argument in arguments if not argument.startswith("-")]
            if command == "table":
                return self.table(*names, skip=skip)
            if command == "types":
                return self.types(names[0], skip)
            if command == "functions":
                return self.functions(names[0], int(names[1]), names[0] + ".")
            if command == "methods":
                return self.methods(names[0])
            raise SystemExit(f"Unknown block {command}")
        page = re.sub(r"<!-- (\w+ [^>]*?) -->", fill, template)
        missing = set(self.source.interfaces) - self.used - HIDDEN
        if missing:
            raise SystemExit(f"Not described on the page: {', '.join(sorted(missing))}")
        return page


EDITS = {
    "editParcelTask": ("寄包裹的子任务", "a parcel task"), "editRedPacketTask": ("寄红包的子任务", "a red packet task"),
    "editPostcardTask": ("寄明信片的子任务", "a postcard task"), "editParcelReward": ("包裹奖励", "a parcel reward"),
    "editRedPacketReward": ("红包奖励", "a red packet reward"), "editPostcardReward": ("明信片奖励", "a postcard reward"),
    "editQuestTitle": ("任务标题", "the title of a quest"), "editQuestSubtitle": ("任务标题下面的小字", "the text under the title"),
    "editQuestDescription": ("任务说明", "the description of a quest"),
}
# Settings of several types that the page explains once.
MENTIONED = {"TableReward", "ItemMatching"}
# Helpers of the declarations that are explained in words, and templates, which have their own page.
HIDDEN = {"ByLocale", "Templates", "TemplateBasics", "SendItem", "SendPostcard", "RedPacketJob", "ChoiceReward", "UnlockClue", "EitherOr",
          "TeamData", "JavaList", "OtherType"}


def main():
    declarations = Declarations(DECLARATIONS.read_text(encoding="utf-8"))
    outdated = []
    for language, (template, target) in PAGES.items():
        source = ROOT / "docs/templates" / template
        page = Page(declarations, language).build(source.read_text(encoding="utf-8"))
        output = WIKI / target
        if "--check" in sys.argv:
            if not output.exists() or output.read_text(encoding="utf-8") != page:
                outdated.append(target)
        else:
            output.write_text(page, encoding="utf-8", newline="\n")
            print(f"Wrote {output.relative_to(ROOT)}")
    if outdated:
        raise SystemExit(f"Run python docs/build-reference.py, outdated: {', '.join(outdated)}")


if __name__ == "__main__":
    main()
