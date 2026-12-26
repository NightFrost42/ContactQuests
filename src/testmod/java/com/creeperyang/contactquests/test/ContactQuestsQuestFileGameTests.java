package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.quest.QuestFiles;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.creeperyang.contactquests.quest.QuestTemplates;
import com.creeperyang.contactquests.quest.QuestValues;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.commands.CommandSource;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.*;
import static com.creeperyang.contactquests.test.ContactQuestsQuestBatchGameTests.*;

/** 导出导入、样板，以及对应的管理员命令。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsQuestFileGameTests {
    private ContactQuestsQuestFileGameTests() {}

    /** 只看 [chapter] 里的内容。 */
    private static Map<String, String> state(GameTestHelper helper, Chapter chapter) throws Exception {
        var codes = chapter.getQuests().stream().flatMap(quest -> java.util.stream.Stream.concat(java.util.stream.Stream.of(quest.getCodeString()),
                java.util.stream.Stream.concat(quest.getTasks().stream(), quest.getRewards().stream()).map(object -> object.getCodeString()))).collect(Collectors.toSet());
        codes.add(chapter.getCodeString());
        var state = new TreeMap<>(ContactQuestsQuestBatchGameTests.state(helper.getLevel()));
        state.keySet().removeIf(key -> codes.stream().noneMatch(key::contains));
        return state;
    }

    private static Map<String, Object> job(String type, Object... fields) {
        var map = new HashMap<String, Object>(Map.of("type", type));
        for (int i = 0; i < fields.length; i += 2) map.put((String) fields[i], fields[i + 1]);
        return map;
    }

    private static Map<String, Object> table(Object... rewards) { return Map.of("rewards", List.of(rewards), "loot_size", 1); }

    /** 带附加数据的物品可以照 /give 命令写成一句话，不装 KubeJS 时也能用；写错了要说清楚错在哪。 */
    @GameTest(template = "contactquestsgametests.empty")
    public static void itemsCanBeWrittenAsInTheGiveCommand(GameTestHelper helper) throws Exception {
        String id = "cqtest:give/" + java.util.UUID.randomUUID();
        String potion = "minecraft:potion{Potion:\"minecraft:swiftness\"}";
        var expected = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
        apply(helper, batch -> {
            batch.chapter(id, Map.of("icon", potion));
            batch.quest(id, id + "/a", Map.of("title", "Potion", "icon", potion, "tasks", List.of(job("parcel", "npc", "Give", "item", "3x " + potion)),
                    "rewards", List.of(job("parcel", "npc", "Give", "item", potion, "count", 2))));
        });
        var task = (ParcelTask) quest(id + "/a").getTasks().iterator().next();
        var reward = (com.creeperyang.contactquests.quest.reward.ParcelReward) quest(id + "/a").getRewards().iterator().next();
        for (var item : List.of(task.getItemStack(), reward.getItem(), icon(quest(id + "/a")), icon(QuestGraphService.INSTANCE.getChapter(helper.getLevel(), id)))) {
            helper.assertTrue(ItemStack.isSameItemSameTags(item, expected), "The potion was not read: " + item);
        }
        helper.assertTrue(task.getMaxProgress() == 3 && reward.getCount() == 2, "The amounts are wrong");
        for (String wrong : List.of("minecraft:potion{Potion:", "minecraft:no_such_thing{Potion:1}", potion + " x")) {
            var result = ContactQuestsQuestBatchGameTests.run(helper.getLevel(), true, batch -> batch.quest(id, id + "/b", Map.of("tasks", List.of(job("parcel", "npc", "Give", "item", wrong)))));
            helper.assertTrue(!result.getOk() && result.toString().contains("Cannot read the item '" + wrong + "'"), "Unhelpful message: " + result);
        }
        apply(helper, batch -> batch.remove(id));
        helper.succeed();
    }

    private static ItemStack icon(dev.ftb.mods.ftbquests.quest.QuestObjectBase object) throws Exception {
        var field = dev.ftb.mods.ftbquests.quest.QuestObjectBase.class.getDeclaredField("rawIcon");
        field.setAccessible(true);
        return (ItemStack) field.get(object);
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void exportedChaptersReadBackUnchanged(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        var graph = QuestGraphService.INSTANCE;
        String id = "cqtest:export/" + player.getUUID(), npc = "导出 " + player.getUUID();
        var named = new ItemStack(Items.DIAMOND_SWORD);
        named.setHoverName(Component.literal("Old \"blade\""));
        named.setDamageValue(7);
        apply(helper, batch -> batch.chapter(id + "/outside", Map.of()));
        apply(helper, batch -> batch.quest(id + "/outside", id + "/elsewhere"));
        apply(helper, batch -> {
            batch.chapter(id, Map.of("title", Map.of("en_us", "Export", "zh_cn", "导出"), "subtitle", List.of("One", "Two"), "icon", "minecraft:book",
                    "defaultQuestShape", "gear", "defaultQuestSize", 1.5, "consumeItems", true, "alwaysInvisible", true, "autofocusId", id + "/b"));
            batch.quest(id, id + "/a", Map.ofEntries(Map.entry("locale", "zh_cn"), Map.entry("title", Map.of("en_us", "First", "zh_cn", "第一单")), Map.entry("subtitle", "Sub"),
                    Map.entry("description", List.of("Line 1", "", "{not a parameter} \"quoted\"")), Map.entry("icon", named), Map.entry("x", -2.25), Map.entry("y", 3),
                    Map.entry("shape", "hexagon"), Map.entry("size", 2), Map.entry("iconScale", 0.5), Map.entry("minWidth", 300), Map.entry("tags", List.of("one", "two")),
                    Map.entry("customId", "export/a"), Map.entry("guidePage", "guide:page"), Map.entry("dependencies", List.of(id + "/b", id + "/elsewhere")),
                    Map.entry("dependencyRequirement", "one_completed"), Map.entry("dependencyControlPoints", Map.of(id + "/b", List.of(List.of(0.5, 1), List.of(-1, 2.25)))),
                    Map.entry("dependencyLineVisibility", Map.of(id + "/b", false, id + "/elsewhere", true)), Map.entry("requiredTags", List.of("线索", "Clue")),
                    Map.entry("tagMode", "ANY"), Map.entry("hideWithoutTags", true), Map.entry("hideIfLocked", true), Map.entry("mutex", List.of(id + "/c")),
                    Map.entry("mutexMode", "NUMBER"), Map.entry("mutexCount", 2), Map.entry("progressionMode", "flexible"), Map.entry("canRepeat", true),
                    Map.entry("repeatCooldown", 90), Map.entry("optional", true), Map.entry("hideTextUntilComplete", false), Map.entry("invisibleUntilTasks", 1),
                    Map.entry("tasks", List.of(
                            job("parcel", "npc", npc, "item", named, "count", 3, "matchComponents", "fuzzy", "title", Map.of("en_us", "Sword", "zh_cn", "剑"), "tags", List.of("t")),
                            job("red_packet", "npc", npc, "item", "minecraft:gold_ingot", "count", 5_000_000_000L, "text", "恭喜"),
                            job("postcard", "npc", npc, "text", "你好\n第二行", "style", "contact:default", "optionalTask", true),
                            job("item", "item", new ItemStack(Items.APPLE), "count", 12, "consumeItems", true),
                            job("kill", "entity", "minecraft:zombie", "value", 9),
                            job("location", "dimension", "minecraft:overworld", "position", List.of(1, -60, 3), "size", List.of(4, 5, 6)),
                            job("observation", "timer", 40, "observationType", "block", "toObserve", "minecraft:stone"),
                            job("fluid", "fluid", "minecraft:water", "amount", 2000), job("xp", "value", 5, "points", true), job("checkmark"))),
                    Map.entry("rewards", List.of(
                            job("parcel", "npc", npc, "item", named, "count", 2, "randomBonus", 3, "ender", true, "unlockTags", List.of("线索"), "teamReward", true),
                            job("red_packet", "npc", npc, "item", "minecraft:emerald", "count", 4, "text", "Thanks", "hideContents", true),
                            job("postcard", "npc", npc, "text", "Reply", "key", id + "/reply"),
                            job("parcel_choice", "npc", npc, "optionLabels", List.of("甲", "乙"), "tableData", table(job("item", "item", named), job("item", "item", "minecraft:emerald", "count", 2))),
                            job("parcel_random", "npc", npc, "tableData", table(job("item", "item", "minecraft:bread", "weight", 2.5))),
                            job("item", "item", named, "count", 2, "randomBonus", 1, "auto", "enabled"),
                            job("command", "command", "/say {p}", "silent", true), job("xp", "xp", 30), job("toast", "description", "Done")))));
            batch.quest(id, id + "/b", Map.of("title", "Second", "dependencies", List.of()));
            batch.quest(id, id + "/c", Map.of("title", "Third"));
        });
        // 编辑器做的任务没有键名，子任务的编号也和脚本不一样。
        var chapter = graph.getChapter(level, id);
        var file = ServerQuestFile.INSTANCE;
        var native_ = new dev.ftb.mods.ftbquests.quest.Quest(file.newID(), chapter);
        chapter.addQuest(native_);
        native_.setRawTitle("Made in the editor");
        native_.addDependency(quest(id + "/a"));
        for (int i = 0; i < 2; i++) {
            var task = new ParcelTask(file.newID(), native_);
            task.setTargetAddressee(npc);
            task.setItemStack(new ItemStack(Items.STICK));
            native_.addTask(task);
        }
        ContactQuestsTestUtil.refreshIndex(file);


        String name = "round trip " + player.getUUID();
        var before = state(helper, chapter);
        var export = QuestFiles.INSTANCE.save(level, List.of(chapter), name);
        String text = Files.readString(export.getFirst());
        helper.assertTrue(export.getSecond().getSkipped().isEmpty() && export.getSecond().getTables().isEmpty(), "Settings were left out: " + export.getSecond().getSkipped() + "\n" + text);
        helper.assertTrue(export.getSecond().getOutside().equals(java.util.Set.of(id + "/elsewhere")), "Wrong outside references: " + export.getSecond().getOutside());
        helper.assertTrue(text.contains("\"npc\": \"" + npc + "\"") && text.contains("\"title\": \"第一单\"") && text.contains("\"weakNbtMatch\": true")
                && text.contains("\"item\": \"minecraft:emerald\"") && text.contains("\"x\": -2.25") && text.contains("\"y\": 3,") && !text.contains("target_addressee"),
                "The exported file is not easy to read: " + text);
        expect(helper, QuestFiles.INSTANCE.load(level, name, false), 0, 0, 0);
        same(helper, before, state(helper, chapter), "Importing an unchanged file changed the quests");

        // 编辑器做的任务不在脚本的键名里，删掉整章再导入，同样要原样回来。
        helper.assertTrue(graph.deleteChapter(level, id) && quest(id + "/a") == null, "The chapter was not removed");
        expect(helper, QuestFiles.INSTANCE.load(level, name, true), 5, 0, 0);
        helper.assertTrue(quest(id + "/a") == null, "Checking a file created quests");
        expect(helper, QuestFiles.INSTANCE.load(level, name, false), 5, 0, 0);
        same(helper, before, state(helper, graph.getChapter(level, id)), "The imported chapter is different");
        String again = Files.readString(QuestFiles.INSTANCE.save(level, List.of(graph.getChapter(level, id)), name).getFirst());
        helper.assertTrue(again.equals(text) && !Files.exists(QuestFiles.INSTANCE.getFolder().resolve(name + ".json.bak")), "Exporting twice gave different files");
        graph.updateQuest(level, id + "/a", Map.of("x", 0));
        QuestFiles.INSTANCE.save(level, List.of(graph.getChapter(level, id)), name + ".json");
        helper.assertTrue(Files.readString(QuestFiles.INSTANCE.getFolder().resolve(name + ".json.bak")).equals(text), "The previous file was not kept");

        // 章节图片只能在编辑器里放，脚本和文件都不能把它们清掉。
        var last = graph.getChapter(level, id);
        last.addImage(new dev.ftb.mods.ftbquests.quest.ChapterImage(last));
        apply(helper, batch -> batch.chapter(id, Map.of("title", "图片还在")));
        helper.assertTrue(last.getImages().size() == 1 && last.getRawTitle().equals("图片还在"), "Defining a chapter again removed its images");
        helper.assertTrue(QuestFiles.INSTANCE.save(level, List.of(last), name).getSecond().getImages() == 1, "The images were not mentioned");
        expect(helper, run(level, false, batch -> { batch.remove(id); batch.remove(id + "/outside"); }), 0, 0, 2);
        helper.succeed();
    }

    /** 别的模组添加的任务类型，只在有值时才写出自己的字段。 */
    private static final class ForeignTask extends dev.ftb.mods.ftbquests.quest.task.CustomTask {
        static final dev.ftb.mods.ftbquests.quest.task.TaskType TYPE = dev.ftb.mods.ftbquests.quest.task.TaskTypes.register(
                new ResourceLocation("cqtest:foreign"), ForeignTask::new, () -> dev.ftb.mods.ftblibrary.icon.Icons.ART);
        private CompoundTag foreign = new CompoundTag();

        ForeignTask(long id, dev.ftb.mods.ftbquests.quest.Quest quest) { super(id, quest); }

        @Override public dev.ftb.mods.ftbquests.quest.task.TaskType getType() { return TYPE; }

        @Override public void writeData(CompoundTag nbt) {
            super.writeData(nbt);
            nbt.merge(foreign);
        }

        @Override public void readData(CompoundTag nbt) {
            super.readData(nbt);
            foreign = new CompoundTag();
            for (String key : List.of("Short", "longs", "Nested_Data", "name")) if (nbt.contains(key)) foreign.put(key, nbt.get(key).copy());
        }
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void typesOfOtherModsKeepTheirData(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:foreign/" + player.getUUID(), name = "foreign " + player.getUUID();
        apply(helper, batch -> {
            batch.chapter(id);
            batch.quest(id, id + "/a", Map.of("tasks", List.of(job(ForeignTask.TYPE.getTypeId().toString(), "name", "Written in a script"))));
        });
        var task = (ForeignTask) task(id + "/a", 0);
        task.foreign = TagParser.parseTag("{Short:3s,longs:[L;1L,-5000000000L],Nested_Data:{f:1.5f,list:[{a:1b},{b:\"snbt:text\"}],d:2.0d},name:\"snbt:odd\"}");
        var chapter = QuestGraphService.INSTANCE.getChapter(level, id);
        var before = state(helper, chapter);
        String text = Files.readString(QuestFiles.INSTANCE.save(level, List.of(chapter), name).getFirst());
        expect(helper, QuestFiles.INSTANCE.load(level, name, false), 0, 0, 0);
        QuestGraphService.INSTANCE.deleteChapter(level, id);
        expect(helper, QuestFiles.INSTANCE.load(level, name, false), 2, 0, 0);
        same(helper, before, state(helper, QuestGraphService.INSTANCE.getChapter(level, id)), "Data of another mod was changed: " + text);
        var wrong = run(level, true, batch -> batch.quest(id, id + "/a", Map.of("tasks", List.of(job("cqtest:foreign", "nmae", "x")))));
        helper.assertTrue(wrong.getErrors().size() == 1 && wrong.getErrors().get(0).contains("nmae") && wrong.getErrors().get(0).contains("no such field"), wrong.toString());
        QuestGraphService.INSTANCE.deleteChapter(level, id);
        helper.succeed();
    }

    private static List<Long> entries(dev.ftb.mods.ftbquests.quest.Quest quest) {
        var table = ((com.creeperyang.contactquests.quest.reward.ParcelRandomReward) quest.getRewards().iterator().next()).getTable();
        return table.getWeightedRewards().stream().map(entry -> entry.getReward().getId()).toList();
    }

    /** 在 FTB 的编辑器里复制任务时，内嵌奖励表里的编号会原样照搬，两个任务用的就是同一组。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void copiedQuestsWithInlineTablesReadBack(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var file = ServerQuestFile.INSTANCE;
        String id = "cqtest:copied/" + player(level).getUUID(), name = "copied " + id.substring(14);
        var prizes = table(Map.of("item", "minecraft:apple"), Map.of("item", "minecraft:bread"));
        apply(helper, batch -> {
            batch.chapter(id);
            batch.quest(id, id + "/a", Map.of("rewards", List.of(job("parcel_choice", "npc", "CQCopied", "tableData", prizes))));
        });
        var chapter = QuestGraphService.INSTANCE.getChapter(level, id);
        var original = quest(id + "/a");
        var copy = dev.ftb.mods.ftbquests.quest.QuestObjectBase.copy(original, () -> new dev.ftb.mods.ftbquests.quest.Quest(file.newID(), chapter));
        chapter.addQuest(copy);
        for (var reward : original.getRewards()) copy.addReward(dev.ftb.mods.ftbquests.quest.QuestObjectBase.copy(reward,
                () -> dev.ftb.mods.ftbquests.quest.reward.RewardType.createReward(file.newID(), copy, reward.getType().getTypeForNBT())));
        ContactQuestsTestUtil.refreshIndex(file);
        String copied = copy.getCodeString();
        helper.assertTrue(entries(copy).equals(entries(original)) && entries(copy).size() == 2, "FTB Quests now gives copies their own IDs; this case is no longer needed");

        var before = state(helper, chapter);
        QuestFiles.INSTANCE.save(level, List.of(chapter), name);
        expect(helper, QuestFiles.INSTANCE.load(level, name, false), 0, 0, 0);
        same(helper, before, state(helper, chapter), "Reading an export back changed copied quests");
        String copiedReward = copy.getRewards().iterator().next().getCodeString();
        expect(helper, apply(helper, batch -> batch.quest(id, copied, Map.of("rewards", List.of(job("parcel_choice", "key", copiedReward, "npc", "CQCopied", "tableData", prizes))))), 0, 0, 0);
        var changed = table(Map.of("item", "minecraft:apple"), Map.of("item", "minecraft:carrot"));
        expect(helper, apply(helper, batch -> batch.quest(id, copied, Map.of("rewards", List.of(job("parcel_choice", "key", copiedReward, "npc", "CQCopied", "tableData", changed))))), 0, 1, 0);
        expect(helper, apply(helper, batch -> batch.quest(id, copied, Map.of("rewards", List.of(job("parcel_choice", "key", copiedReward, "npc", "CQCopied", "tableData", prizes))))), 0, 1, 0);
        same(helper, before, state(helper, chapter), "Changing a copied reward table and back left traces");

        QuestGraphService.INSTANCE.deleteChapter(level, id);
        expect(helper, QuestFiles.INSTANCE.load(level, name, false), 3, 0, 0);
        var first = entries(quest(id + "/a"));
        var second = entries(quest(copied));
        // 这个版本的 FTB Quests 不保存表内条目的编号，全部是 0，不会互相冲突。
        helper.assertTrue(first.equals(List.of(0L, 0L)) && second.equals(first), "FTB Quests now stores IDs of table entries: " + first + " and " + second);
        expect(helper, QuestFiles.INSTANCE.load(level, name, false), 0, 0, 0);
        QuestGraphService.INSTANCE.deleteChapter(level, id);
        helper.succeed();
    }

    /** 去掉指向已删除对象的引用。它们本来就不起作用，读回时会顺便清掉。 */
    private static String withoutDeadReferences(String value) {
        return java.util.regex.Pattern.compile("(autofocus_id:)?\"([0-9A-F]{16})\",?").matcher(value).replaceAll(match ->
                ServerQuestFile.INSTANCE.getBase(Long.parseUnsignedLong(match.group(2), 16)) == null ? "" : java.util.regex.Matcher.quoteReplacement(match.group())).replace(",]", "]");
    }

    /** 别的测试留下的任务也算数：不管怎么做出来的，导出后都要能读回，而且没有变化。 */
    @GameTest(template = "contactquestsgametests.empty", batch = "cq_quest_reload", timeoutTicks = 200)
    public static void everyChapterCanBeExported(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var file = ServerQuestFile.INSTANCE;
        var problems = new ArrayList<String>();
        for (var chapter : List.copyOf(file.getAllChapters())) {
            var export = QuestFiles.INSTANCE.save(level, List.of(chapter), "every chapter").getSecond();
            var result = QuestFiles.INSTANCE.load(level, "every chapter", true);
            if (!export.getSkipped().isEmpty()) problems.add(chapter + " skipped " + export.getSkipped());
            if (result.getOk() && result.getCreated() + result.getUpdated() + result.getRemoved() == 0) continue;
            if (!result.getOk()) {
                problems.add(chapter + ": " + result);
                continue;
            }
            var before = state(helper, chapter);
            QuestFiles.INSTANCE.load(level, "every chapter", false);
            var after = state(helper, chapter);
            before.forEach((key, value) -> {
                if (!withoutDeadReferences(value).equals(after.get(key))) problems.add(key + "\n    " + value + "\n    " + after.get(key));
            });
        }
        helper.assertTrue(problems.isEmpty(), problems.size() + " chapter(s) cannot be read back: " + String.join("\n", problems));
        helper.succeed();
    }

    private static Map<String, Object> with(Map<String, Object> base, Object... more) {
        var map = new HashMap<>(base);
        for (int i = 0; i < more.length; i += 2) map.put((String) more[i], more[i + 1]);
        return map;
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void templatesFillInQuests(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:template/" + player.getUUID(), npc = "CQTemplate_" + player.getUUID();
        var required = Map.of("send_item", Map.<String, Object>of("npc", npc, "item", "minecraft:iron_ingot"),
                "send_postcard", Map.<String, Object>of("npc", npc, "text", "Hello", "reply", "Hi"),
                "red_packet", Map.<String, Object>of("npc", npc, "item", "minecraft:coal", "blessing", "Luck"),
                "choice_reward", Map.<String, Object>of("npc", npc, "item", "minecraft:coal"),
                "unlock_clue", Map.<String, Object>of("npc", npc, "item", "minecraft:coal", "letter", "Look north", "clue", "north"),
                "either_or", Map.<String, Object>of("firstNpc", npc, "firstItem", "minecraft:coal", "secondNpc", npc + "2", "secondItem", "minecraft:stick"));
        helper.assertTrue(required.keySet().equals(java.util.Set.copyOf(QuestTemplates.INSTANCE.getBundled())), "Not every bundled template is tested");
        var keys = new HashMap<String, List<String>>();
        apply(helper, batch -> {
            batch.chapter(id);
            required.forEach((name, values) -> keys.put(name, batch.template(name, with(values, "chapter", id, "key", id + "/" + name))));
        });
        for (var entry : keys.entrySet()) for (String key : entry.getValue()) {
            var quest = quest(key);
            String text = quest.getRawTitle() + quest.getRawDescription();
            helper.assertTrue(!com.creeperyang.contactquests.quest.QuestTexts.INSTANCE.name(quest).getString().isEmpty() && !text.contains("{") && !quest.getTasks().isEmpty(), entry.getKey() + " was not filled in: " + text);
        }
        helper.assertTrue(keys.get("unlock_clue").equals(List.of(id + "/unlock_clue", id + "/unlock_clue/found")) && keys.get("either_or").size() == 2, "Unexpected quests: " + keys);
        // 不写标题时按物品显示，同一个收件人的几个订单才分得清。
        var sent = quest(id + "/send_item");
        String shown = com.creeperyang.contactquests.quest.QuestTexts.INSTANCE.name(sent).getString();
        helper.assertTrue(sent.getRawTitle().isEmpty() && shown.contains(npc) && shown.contains("×8") && sent.getRawDescription().toString().contains("寄给" + npc)
                        && ((ParcelTask) task(id + "/send_item", 0)).getCount() == 8,
                "Defaults or parameters inside a text are wrong: " + shown + " / " + sent.getRawDescription());

        // 填写的数量保留数字类型；x、y 是整组任务的偏移；前置加给没有自己前置的任务。
        apply(helper, batch -> batch.template("either_or", with(required.get("either_or"), "chapter", id, "key", id + "/moved", "firstCount", 3.0, "x", 10, "y", 2,
                "dependencies", List.of(id + "/send_item"), "locale", "en_us")));
        var second = quest(id + "/moved/second");
        helper.assertTrue(((ParcelTask) task(id + "/moved/first", 0)).getCount() == 3 && second.getX() == 11.5 && second.getY() == 2
                && second.getRawTitle().equals("Help " + npc + "2") && second.streamDependencies().anyMatch(object -> object == quest(id + "/send_item")),
                "Shared parameters were not used: " + second.getRawTitle());

        var wrong = run(level, false, batch -> {
            batch.template("send_itm", Map.of("chapter", id, "key", id + "/x"));
            batch.template("send_item", Map.of("chapter", id, "key", id + "/x", "npc", npc));
            batch.template("send_item", Map.of("chapter", id, "key", id + "/x", "npc", npc, "itm", "minecraft:coal"));
            batch.template("send_item", Map.of("npc", npc));
            batch.template("../quests/x", Map.of("chapter", id, "key", id + "/x"));
            batch.template("send_item", Map.of("chapter", id, "key", id + "/x", "npc", npc, "item", "minecraft:caol"));
        }).getErrors();
        helper.assertTrue(wrong.equals(List.of("template 'send_itm': there is no template called 'send_itm'; did you mean 'send_item'?",
                "template 'send_item': please also write item", "template 'send_item': Unknown parameter 'itm'; did you mean 'item'?",
                "template 'send_item': please also write chapter", "template '../quests/x': '../quests/x' cannot be used as a file name",
                "quest '" + id + "/x' > task 1 > item: Unknown item 'minecraft:caol'; did you mean 'minecraft:coal'?")), "Unhelpful messages: " + wrong);

        // 整合包可以换掉自带的样板；文件里也能套用样板。
        var own = QuestTemplates.INSTANCE.getFolder().resolve("send_item.json");
        boolean existed = Files.exists(own);
        Files.createDirectories(own.getParent());
        byte[] old = existed ? Files.readAllBytes(own) : null;
        try {
            Files.writeString(own, "{ // our own\n \"parameters\": {\"npc\": null}, \"quests\": [{\"key\": \"{key}\", \"title\": \"Pack {npc}\", \"tasks\": [{\"type\": \"checkmark\"}]}] }");
            String name = "templates " + player.getUUID();
            Files.writeString(QuestFiles.INSTANCE.getFolder().resolve(name + ".json"), QuestValues.INSTANCE.write(Map.of("chapters", List.of(Map.of("key", id, "quests",
                    List.of(Map.of("template", "send_item", "key", id + "/own", "npc", npc)))))));
            expect(helper, QuestFiles.INSTANCE.load(level, name, false), 1, 0, 0);
            helper.assertTrue(quest(id + "/own").getRawTitle().equals("Pack " + npc) && quest(id + "/send_item") != null, "The pack's own template was not used");
        } finally {
            if (existed) Files.write(own, old); else Files.delete(own);
        }
        helper.succeed();
    }

    private static final class Messages implements CommandSource {
        final List<String> lines = new ArrayList<>();

        @Override public void sendSystemMessage(Component message) { lines.add(message.getString()); }

        @Override public boolean acceptsSuccess() { return true; }

        @Override public boolean acceptsFailure() { return true; }

        @Override public boolean shouldInformAdmins() { return false; }
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void questFileCommands(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:command/" + player.getUUID(), npc = "CQCommand_" + player.getUUID(), name = "command " + player.getUUID();
        apply(helper, batch -> {
            batch.chapter(id, Map.of("title", "Commands"));
            batch.quest(id, id + "/a", Map.of("title", "A", "tasks", List.of(job("parcel", "npc", npc, "item", "minecraft:apple"))));
        });
        var messages = new Messages();
        var dispatcher = level.getServer().getCommands().getDispatcher();
        var admin = level.getServer().createCommandSourceStack().withSource(messages);
        String quoted = '"' + name + '"';
        int exported = dispatcher.execute("contactquests admin export \"" + id + "\" " + quoted, admin);
        var path = QuestFiles.INSTANCE.getFolder().resolve(name + ".json");
        helper.assertTrue(exported == 1 && Files.exists(path) && messages.lines.size() == 1 && messages.lines.get(0).contains(name + ".json"), "Export: " + messages.lines);
        var suggestions = dispatcher.getCompletionSuggestions(dispatcher.parse("contactquests admin import ", admin)).get().getList().stream().map(suggestion -> suggestion.getText()).toList();
        helper.assertTrue(suggestions.contains(quoted), "Files are not suggested: " + suggestions);

        Files.writeString(path, Files.readString(path).replace("\"title\": \"A\"", "\"title\": \"Edited in a file\""));
        messages.lines.clear();
        helper.assertTrue(dispatcher.execute("contactquests admin import " + quoted + " check", admin) == 1 && quest(id + "/a").getRawTitle().equals("A")
                && messages.lines.size() == 1 && messages.lines.get(0).contains("1"), "Check: " + messages.lines);
        helper.assertTrue(dispatcher.execute("contactquests admin import " + quoted, admin) == 1 && quest(id + "/a").getRawTitle().equals("Edited in a file"),
                "Import: " + messages.lines);

        Files.writeString(path, Files.readString(path).replace("minecraft:apple", "minecraft:aple").replace("\"npc\"", "\"npcc\""));
        messages.lines.clear();
        helper.assertTrue(dispatcher.execute("contactquests admin import " + quoted, admin) == 0 && messages.lines.size() == 3
                && messages.lines.stream().anyMatch(line -> line.contains("did you mean 'minecraft:apple'?")), "Mistakes are not explained: " + messages.lines);
        Files.writeString(path, "{\n  \"chapters\": [\n    { \"key\": \"x\" \"title\": 1 }\n  ]\n}");
        messages.lines.clear();
        helper.assertTrue(dispatcher.execute("contactquests admin import " + quoted, admin) == 0 && messages.lines.size() == 1 && messages.lines.get(0).contains("line 3"),
                "A broken file is not explained: " + messages.lines);
        messages.lines.clear();
        for (String bad : List.of("\"../outside\"", "\"a/b\"", "\"C:x\"", "missing_file")) helper.assertTrue(
                dispatcher.execute("contactquests admin import " + bad, admin) == 0, bad + " was accepted");
        helper.assertTrue(dispatcher.execute("contactquests admin export nothing_here", admin) == 0 && dispatcher.execute("contactquests admin export \"" + id + "\" \"../x\"", admin) == 0
                && messages.lines.size() == 6, "Unusable names: " + messages.lines);

        // 样板写到整合包目录后可以随便改，再次运行不会盖掉。
        var template = QuestTemplates.INSTANCE.getFolder().resolve("red_packet.json");
        messages.lines.clear();
        dispatcher.execute("contactquests admin setup", admin);
        String original = Files.readString(template);
        helper.assertTrue(original.equals(QuestTemplates.INSTANCE.bundled("red_packet")), "The template was not written: " + messages.lines);
        var scripts = net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().resolve(com.creeperyang.contactquests.config.StarterFiles.SCRIPTS);
        for (String script : java.util.stream.Stream.concat(java.util.stream.Stream.of("contactquests.d.ts"),
                com.creeperyang.contactquests.config.StarterFiles.INSTANCE.getExamples().stream().map(example -> example + ".js")).toList()) {
            helper.assertTrue(Files.readString(scripts.resolve(script)).equals(com.creeperyang.contactquests.config.StarterFiles.INSTANCE.script(script)), script + " was not written");
        }
        helper.assertTrue(messages.lines.get(messages.lines.size() - 1).contains("server_scripts"), "The next step is not explained: " + messages.lines);
        Files.writeString(template, original.replace("16", "17"));
        messages.lines.clear();
        dispatcher.execute("contactquests admin setup", admin);
        helper.assertTrue(Files.readString(template).contains("17") && messages.lines.size() == 2 && messages.lines.get(1).contains("red_packet.json"),
                "An edited template was overwritten or not mentioned: " + messages.lines);
        Files.delete(template);
        dispatcher.execute("contactquests admin setup", admin);
        helper.assertTrue(Files.readString(template).equals(original), "A deleted template did not come back");
        helper.assertTrue(messages.lines.stream().noneMatch(line -> line.contains("contactquests.command")), "Untranslated text: " + messages.lines);
        helper.succeed();
    }
}
