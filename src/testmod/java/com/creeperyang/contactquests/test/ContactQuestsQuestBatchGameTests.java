package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin;
import com.creeperyang.contactquests.data.DataManager;
import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.creeperyang.contactquests.quest.QuestGraphSync;
import com.creeperyang.contactquests.quest.reward.ParcelReward;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.creeperyang.contactquests.quest.task.PostcardTask;
import com.creeperyang.contactquests.quest.task.RedPacketTask;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.*;

/** 批量定义任务：重复运行、出错撤回、报错内容、只检查，以及和编辑器、存档覆写的配合。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsQuestBatchGameTests {
    private ContactQuestsQuestBatchGameTests() {}

    static QuestGraphBatch.Result run(ServerLevel level, boolean checkOnly, Consumer<QuestGraphBatch> define) {
        var result = QuestGraphBatch.Companion.run(level, checkOnly, batch -> {
            define.accept(batch);
            return kotlin.Unit.INSTANCE;
        });
        // 只检查、被撤回和没有变化的批次也不能让收件人索引作废。
        if (DataManager.targetsDirty) throw new IllegalStateException("The mail index was left out of date by: " + result);
        return result;
    }

    static QuestGraphBatch.Result apply(GameTestHelper helper, Consumer<QuestGraphBatch> define) {
        var result = run(helper.getLevel(), false, define);
        helper.assertTrue(result.getOk(), result.toString());
        return result;
    }

    static void expect(GameTestHelper helper, QuestGraphBatch.Result result, int created, int updated, int removed) {
        helper.assertTrue(result.getOk() && result.getCreated() == created && result.getUpdated() == updated && result.getRemoved() == removed,
                "Expected " + created + "/" + updated + "/" + removed + " but got: " + result);
    }

    static Quest quest(String key) { return QuestGraphService.INSTANCE.getQuest(ServerQuestFile.INSTANCE.server.overworld(), key); }

    static Task task(String key, int index) { return List.copyOf(quest(key).getTasks()).get(index); }

    private static Map<String, Object> parcel(String npc, Object item, Object count) {
        return Map.of("type", "parcel", "npc", npc, "item", item, "count", count);
    }

    /** 快照之外再记下对象的先后顺序、反向前置、其他语言的文字和玩家进度。 */
    static Map<String, String> state(ServerLevel level, TeamData... teams) throws Exception {
        var file = ServerQuestFile.INSTANCE;
        var result = new TreeMap<>(ContactQuestsRhinoBoundaryAssertions.snapshot(level));
        for (var chapter : file.getAllChapters()) {
            result.put(chapter + ":quests", chapter.getQuests().stream().map(object -> object.getCodeString()).toList().toString());
            for (var quest : chapter.getQuests()) {
                result.put(quest.getCodeString() + ":children", quest.getTasks().stream().map(object -> object.getCodeString()).toList()
                        + "" + quest.getRewards().stream().map(object -> object.getCodeString()).toList());
                result.put(quest.getCodeString() + ":dependants", quest.getDependants().stream().map(object -> object.getCodeString()).sorted().toList().toString());
                var extension = (IQuestExtension) (Object) quest;
                result.put(quest.getCodeString() + ":saved", extension.contactQuests$getTitleOverrides() + "" + extension.contactQuests$getSubtitleOverrides()
                        + extension.contactQuests$getDescriptionOverrides());
                for (String locale : List.of("en_us", "zh_cn")) result.put(quest.getCodeString() + ":" + locale, title(quest, locale));
                for (var task : quest.getTasks()) {
                    result.put(task.getCodeString() + ":title", title(task, "zh_cn"));
                    for (var team : teams) result.put(task.getCodeString() + ":" + team.getTeamId(), "" + team.getProgress(task));
                }
            }
        }
        return result;
    }

    private static String title(QuestObjectBase object, String locale) {
        return ServerQuestFile.INSTANCE.getTranslationManager().getEntry(object, locale,
                dev.ftb.mods.ftbquests.quest.translation.TranslationKey.TITLE).left().orElse("");
    }

    static void same(GameTestHelper helper, Map<String, String> before, Map<String, String> after, String message) {
        if (before.equals(after)) return;
        var keys = new java.util.TreeSet<>(before.keySet());
        keys.addAll(after.keySet());
        keys.removeIf(key -> java.util.Objects.equals(before.get(key), after.get(key)));
        String key = keys.first();
        helper.fail(message + ": " + keys.size() + " difference(s), first " + key + "\n  before " + before.get(key) + "\n  after " + after.get(key));
    }

    private static Consumer<QuestGraphBatch> guild(String id, String npc, int amount) {
        return batch -> {
            batch.chapter(id, Map.of("title", "Guild", "subtitle", List.of("First line"), "autofocusId", id + "/b"));
            batch.quest(id, id + "/a", Map.of("title", Map.of("en_us", "First", "zh_cn", "第一单"), "dependencies", List.of(id + "/b"),
                    "mutex", List.of(id + "/c/task/0"), "requiredTags", List.of("CQBatch"), "x", 3, "y", 1.5,
                    "tasks", List.of(parcel(npc, "minecraft:iron_ingot", amount), Map.of("type", "postcard", "npc", npc, "text", "Hello", "title", "Letter")),
                    "rewards", List.of(Map.of("type", "red_packet", "npc", npc, "item", "2x minecraft:emerald", "text", "Thanks", "hideContents", true),
                            Map.of("type", "item", "item", new ItemStack(Items.BREAD, 5)))));
            batch.quest(id, id + "/b", Map.of("title", "Second", "description", "One line", "tasks", List.of(Map.of("type", "checkmark"))));
            batch.quest(id, id + "/c", Map.of("tasks", List.of(Map.of("type", "red_packet", "npc", npc, "item", "minecraft:gold_ingot", "text", "Luck"))));
        };
    }

    /** 重新读取任务文件会换掉所有任务对象，所以这几项单独跑，不和其他测试同时进行。 */
    @GameTest(template = "contactquestsgametests.empty", batch = "cq_quest_reload", timeoutTicks = 200)
    public static void batchDefinesQuestsAndRepeatsQuietly(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:batch/" + player.getUUID(), npc = "CQBatch_" + player.getUUID();
        expect(helper, run(level, false, guild(id, npc, 4)), 4, 0, 0);

        var first = quest(id + "/a");
        var parcel = (ParcelTask) task(id + "/a", 0);
        var postcard = (PostcardTask) task(id + "/a", 1);
        var luck = (RedPacketTask) task(id + "/c", 0);
        var rewards = List.copyOf(first.getRewards());
        var packet = (com.creeperyang.contactquests.quest.reward.RedPacketReward) rewards.get(0);
        var bread = (dev.ftb.mods.ftbquests.quest.reward.ItemReward) rewards.get(1);
        helper.assertTrue(parcel.getTargetAddressee().equals(npc) && parcel.getItemStack().is(Items.IRON_INGOT) && parcel.getCount() == 4
                && postcard.getTargetAddressee().equals(npc) && postcard.getPostcardText().equals("Hello") && title(postcard, "en_us").equals("Letter")
                && luck.getBlessing().equals("Luck") && luck.getItemStack().is(Items.GOLD_INGOT), "A task lost one of its shorthand fields");
        helper.assertTrue(packet.getTargetAddressee().equals(npc) && packet.getCount() == 2 && packet.getItem().is(Items.EMERALD) && packet.getBlessing().equals("Thanks")
                && packet.getHideContents() && bread.getItem().is(Items.BREAD) && bread.getCount() == 5, "A reward lost one of its shorthand fields");
        var rules = ((IQuestExtension) (Object) first).contactQuests$getRules();
        helper.assertTrue(first.streamDependencies().toList().equals(List.of(quest(id + "/b"))) && rules.mutexIds.equals(List.of(luck.getCodeString()))
                && rules.requiredTags.equals(List.of("CQBatch")) && quest(id + "/b").getDependants().contains(first), "References to later quests were not connected");
        helper.assertTrue(first.getX() == 3 && first.getY() == 1.5 && quest(id + "/b").getY() == 3 && quest(id + "/c").getX() == 1.5
                && title(first, "zh_cn").equals("第一单") && title(first, "en_us").equals("First")
                && quest(id + "/b").getRawDescription().equals(List.of("One line")), "Positions or texts differ from the definition");

        QuestGraphSync.INSTANCE.flush();
        var path = ContactQuestsGraphSyncGameTests.chapterFile(first);
        String saved = Files.readString(path);
        helper.assertTrue(saved.contains("autofocus_id: \"" + quest(id + "/b").getCodeString() + "\""), "The chapter does not focus the named quest");
        var recorder = new ContactQuestsGraphSyncGameTests.Recorder(player);
        var everyone = ContactQuestsGraphSyncGameTests.players(player);
        everyone.add(player);
        try {
            var before = state(level);
            expect(helper, run(level, false, guild(id, npc, 4)), 0, 0, 0);
            same(helper, before, state(level), "Running the same definition again changed the quests");
            Files.writeString(path, saved + "\n");
            QuestGraphSync.INSTANCE.flush();
            helper.assertTrue(recorder.updates() == 0 && Files.readString(path).equals(saved + "\n"), "An unchanged batch was saved or sent");

            // 重启后从文件读回的任务也要算作没有变化。
            ServerQuestFile.INSTANCE.load();
            expect(helper, run(level, false, guild(id, npc, 4)), 0, 0, 0);
            // 重新读取文件后要整份发送一次，之后才又能逐个发送。
            QuestGraphSync.INSTANCE.graphChanged(ServerQuestFile.INSTANCE);
            QuestGraphSync.INSTANCE.flush();
            int sent = recorder.updates();

            var team = ServerQuestFile.INSTANCE.getOrCreateTeamData(player);
            team.setProgress(task(id + "/a", 0), 3);
            var kept = task(id + "/a", 0);
            expect(helper, run(level, false, guild(id, npc, 9)), 0, 1, 0);
            helper.assertTrue(task(id + "/a", 0) == kept && ((ParcelTask) kept).getCount() == 9 && team.getProgress(kept) == 3,
                    "Changing an amount replaced the task or lost progress");
            QuestGraphSync.INSTANCE.flush();
            helper.assertTrue(recorder.updates() == sent + 1 && recorder.edited() == 1 && Files.readString(ContactQuestsGraphSyncGameTests.chapterFile(kept)).contains("count: 9L"),
                    "A changed batch was not saved and sent once");
        } finally {
            everyone.remove(player);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void failedBatchRestoresEverything(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:rollback/" + player.getUUID(), npc = "CQRollback_" + player.getUUID();
        apply(helper, guild(id, npc, 4));
        apply(helper, batch -> batch.chapter(id + "/other"));
        var graph = QuestGraphService.INSTANCE;
        String first = id + "/a", second = id + "/b", third = id + "/c";
        ContactKubeJSPlugin.editQuestTitleSaved(level, first, "只在这个存档", "zh_cn");
        ContactKubeJSPlugin.editParcelTaskSaved(level, first + "/task/0", null, 21, null);
        var team = ServerQuestFile.INSTANCE.getOrCreateTeamData(player);
        team.setProgress(task(first, 0), 2);
        QuestGraphSync.INSTANCE.flush();
        // 同时进行的其他用例可能改了任务还没有存，先存好，免得算到这里头上。
        ServerQuestFile.INSTANCE.saveNow();

        Map<String, Consumer<QuestGraphBatch>> stages = Map.ofEntries(
                Map.entry("create", batch -> guild(id + "/new", npc, 1).accept(batch)),
                Map.entry("update", batch -> guild(id, npc + "_x", 40).accept(batch)),
                Map.entry("texts", batch -> batch.quest(id, first, Map.of("title", Map.of("zh_cn", "改了", "en_us", "Changed"), "description", List.of("New")))),
                Map.entry("move", batch -> batch.quest(id + "/other", second)),
                Map.entry("rewire", batch -> {
                    batch.quest(id, second, Map.of("dependencies", List.of(first)));
                    batch.quest(id, first, Map.of("dependencies", List.of(third)));
                }),
                Map.entry("children", batch -> batch.quest(id, first, Map.of("rewards", List.of(), "tasks", List.of(
                        Map.of("type", "checkmark"), parcel(npc, "minecraft:stone", 1), parcel(npc, "minecraft:dirt", 1))))),
                Map.entry("remove", batch -> { batch.remove(id + "/other"); batch.remove(third); batch.remove(first + "/task/1"); }),
                Map.entry("older calls", batch -> {
                    graph.createQuest(level, id, id + "/direct", "Direct", Map.of("dependencies", List.of(first)));
                    graph.addTask(level, id + "/direct", id + "/direct/task", "parcel", new net.minecraft.nbt.CompoundTag());
                    graph.updateQuest(level, first, Map.of("title", "Direct", "x", 77, "locale", "zh_cn"));
                    graph.moveQuest(level, third, id + "/other");
                    graph.deleteQuest(level, second);
                    if (graph.getQuest(level, second) != null || graph.listQuests(level, id).stream().anyMatch(q -> q.getRawTitle().equals("Second")))
                        throw new IllegalStateException("A quest deleted in the batch can still be found");
                }));
        for (var stage : stages.entrySet()) {
            var before = state(level, team);
            var broken = run(level, false, batch -> {
                stage.getValue().accept(batch);
                batch.quest(id, id + "/broken", Map.of("dependencies", List.of("no/such/quest")));
            });
            helper.assertTrue(broken.getErrors().size() == 1 && broken.getErrors().get(0).contains("no/such/quest"), stage.getKey() + ": " + broken);
            same(helper, before, state(level, team), "A failed batch left changes behind after '" + stage.getKey() + "'");
            boolean thrown = false;
            try {
                run(level, false, batch -> { stage.getValue().accept(batch); throw new IllegalStateException("script error"); });
            } catch (IllegalStateException expected) { thrown = expected.getMessage().equals("script error"); }
            helper.assertTrue(thrown, "The script's own error was hidden");
            same(helper, before, state(level, team), "An interrupted batch left changes behind after '" + stage.getKey() + "'");
            var checked = run(level, true, stage.getValue());
            helper.assertTrue(checked.getOk(), stage.getKey() + ": " + checked);
            same(helper, before, state(level, team), "Checking changed the quests after '" + stage.getKey() + "'");
        }
        QuestGraphSync.INSTANCE.flush();
        var before = state(level, team);
        ServerQuestFile.INSTANCE.saveNow();
        same(helper, before, state(level, team), "Undone work was written to the quest files");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void batchReportsEveryProblem(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        String id = "cqtest:report/" + player(level).getUUID();
        var before = state(level);
        var bundle = new HashMap<String, Object>(Map.of("shape", "circle", "size", 99, "titel", "Typo", "dependencies", List.of(id + "/jbo_2"), "tasks", List.of(
                Map.of("type", "parsel", "item", "minecraft:apple"),
                Map.of("type", "parcel", "item", "minecraft:irn_ingot", "cuont", 3, "count", 0),
                Map.of("type", "parcel"),
                "not an object")));
        bundle.put("rewards", Map.of("type", "parcel"));
        var result = run(level, false, batch -> {
            batch.chapter(id, Map.of("title", 5));
            batch.quest(id, id + "/job_1", bundle);
            batch.quest(id, id + "/job_2", Map.of("dependencies", List.of(id + "/job_3")));
            batch.quest(id, id + "/job_3", Map.of("dependencies", List.of(id + "/job_2")));
            batch.quest(id, id + "/job_2");
            batch.quest(id + "/missing", id + "/job_4");
            batch.quest(id, "Bad Key");
        });
        String quest = "quest '" + id + "/job_1'";
        var expected = List.of(
                "chapter '" + id + "' > title: must be a string",
                quest + " > titel: there is no such setting; did you mean 'title'?",
                quest + " > size: must be finite in 0.0..8.0",
                quest + " > task 1: Unknown task type 'parsel'; did you mean 'parcel'?",
                quest + " > task 2 > item: Unknown item 'minecraft:irn_ingot'; did you mean 'minecraft:iron_ingot'?",
                quest + " > task 2 > cuont: Unknown field 'cuont'; did you mean 'count'?",
                quest + " > task 2 > count: must be in 1..9223372036854775807",
                quest + " > task 3: item is missing",
                quest + " > task 4: must be an object, for example { type: 'parcel', item: 'minecraft:apple' }",
                quest + " > rewards: must be a list, for example [{ type: 'parcel', item: 'minecraft:apple' }]",
                quest + " > dependencies: No quest or task or chapter is called '" + id + "/jbo_2'; did you mean '" + id + "/job_2'?",
                "quest '" + id + "/job_2': the quest key '" + id + "/job_2' is used twice in this batch",
                "quest '" + id + "/job_4': No chapter is called '" + id + "/missing'");
        for (String line : expected) helper.assertTrue(result.getErrors().stream().anyMatch(line::equals), "Missing: " + line + "\n" + result);
        helper.assertTrue(result.getErrors().stream().anyMatch(line -> line.contains("the dependencies form a circle") && line.contains("job_2 -> ")
                && line.contains("job_3")), "The circle was not described: " + result);
        helper.assertTrue(result.getErrors().stream().anyMatch(line -> line.startsWith("quest 'Bad Key': 'Bad Key' is not a usable key")), result.toString());
        helper.assertTrue(result.getErrors().size() == expected.size() + 2, "Unexpected follow-up errors: " + result);
        same(helper, before, state(level), "A rejected batch changed the quests");
        helper.assertTrue(QuestGraphBatch.Companion.run(level, true, batch -> { throw new IllegalStateException("stopped here"); })
                .getErrors().equals(List.of("The script stopped early: stopped here")), "Checking did not report the script error");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void batchKeepsProgressEditorWorkAndWorldEdits(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:keep/" + player.getUUID(), npc = "CQKeep_" + player.getUUID(), key = id + "/a";
        apply(helper, batch -> {
            batch.chapter(id);
            for (int i = 0; i < 9; i++) batch.quest(id, id + "/grid_" + i);
            batch.quest(id, key, Map.of("tasks", List.of(parcel(npc, "minecraft:apple", 3), parcel(npc, "minecraft:bread", 2), Map.of("type", "checkmark"))));
        });
        helper.assertTrue(quest(id + "/grid_7").getX() == 10.5 && quest(id + "/grid_8").getX() == 0 && quest(id + "/grid_8").getY() == 1.5,
                "New quests are not laid out in rows");

        // 编辑器里挪过的位置、加过的任务，在脚本没写这些内容时要保留。
        QuestGraphService.INSTANCE.updateQuest(level, id + "/grid_0", Map.of("x", -4, "y", -2));
        var extra = QuestGraphService.INSTANCE.addTask(level, id + "/grid_0", id + "/extra", "checkmark", new net.minecraft.nbt.CompoundTag());
        apply(helper, batch -> { batch.quest(id, id + "/grid_0", Map.of("title", "Moved")); batch.quest(id, id + "/late"); });
        helper.assertTrue(quest(id + "/grid_0").getX() == -4 && quest(id + "/grid_0").getTasks().contains(extra) && quest(id + "/late").getY() == 3,
                "The batch moved a quest, dropped its tasks or covered another quest");

        // 存档覆写只在脚本改了同一个字段时失效。
        String apples = key + "/task/0";
        var parcel = (ParcelTask) task(key, 0);
        helper.assertTrue(ContactKubeJSPlugin.editParcelTaskSaved(level, apples, null, 21, npc + "_world"), "World edit was rejected");
        Consumer<QuestGraphBatch> reordered = batch -> batch.quest(id, key, Map.of("tasks", List.of(
                Map.of("type", "checkmark", "key", key + "/task/2"),
                Map.of("type", "parcel", "npc", npc, "item", "minecraft:golden_apple", "count", 3, "key", apples))));
        var team = ServerQuestFile.INSTANCE.getOrCreateTeamData(player);
        var bread = task(key, 1);
        team.setProgress(bread, 1);
        apply(helper, reordered);
        helper.assertTrue(parcel.getItemStack().is(Items.GOLDEN_APPLE) && parcel.getCount() == 21 && parcel.getTargetAddressee().equals(npc + "_world"),
                "An unrelated change removed this world's own edits: " + parcel.getCount() + " " + parcel.getTargetAddressee());
        helper.assertTrue(quest(key).getTasks().stream().map(object -> object.getCodeString()).toList().equals(List.of(
                        QuestGraphService.INSTANCE.getTask(level, key + "/task/2").getCodeString(), parcel.getCodeString()))
                        && team.getProgress(bread) == 0 && ServerQuestFile.INSTANCE.getBase(bread.id) == null, "Tasks were not reordered or the removed one stayed");
        expect(helper, run(level, false, reordered), 0, 0, 0);
        apply(helper, batch -> batch.quest(id, key, Map.of("tasks", List.of(
                Map.of("type", "checkmark", "key", key + "/task/2"), Map.of("type", "parcel", "npc", npc, "item", "minecraft:golden_apple", "count", 5, "key", apples)))));
        helper.assertTrue(parcel.getCount() == 5 && parcel.getTargetAddressee().equals(npc + "_world"), "The changed field kept the old world edit");

        // 同一个键名换类型：任务重新开始。
        team.setProgress(parcel, 4);
        apply(helper, batch -> batch.quest(id, key, Map.of("tasks", List.of(Map.of("type", "red_packet", "npc", npc, "item", "minecraft:apple", "key", apples)))));
        helper.assertTrue(task(key, 0) instanceof RedPacketTask && task(key, 0).id == parcel.id && team.getProgress(task(key, 0)) == 0,
                "A task of another type kept the old progress");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void scriptsDefineQuestsOnReload(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        ContactQuestsBatchScript.run("batch");
        try {
            ContactQuestsBatchScript.phase = "define";
            ContactKubeJSPlugin.loadPersistentData(level.getServer());
            var quest = quest("cqtest:script/event_2");
            helper.assertTrue(quest != null && quest.getRawTitle().equals("Event 2") && ((ParcelTask) task("cqtest:script/event_2", 0)).getCount() == 8,
                    "ContactEvents.quests did not define its quests");
            var before = state(level);
            ContactQuestsBatchScript.phase = "invalid";
            ContactKubeJSPlugin.loadPersistentData(level.getServer());
            same(helper, before, state(level), "A mistake in ContactEvents.quests was partly applied");
            ContactQuestsBatchScript.phase = "throw";
            ContactKubeJSPlugin.loadPersistentData(level.getServer());
            same(helper, before, state(level), "An error in ContactEvents.quests was partly applied");
            ContactQuestsBatchScript.phase = "change";
            ContactKubeJSPlugin.loadPersistentData(level.getServer());
            helper.assertTrue(quest("cqtest:script/event_2") == quest && ((ParcelTask) task("cqtest:script/event_2", 0)).getCount() == 9,
                    "Reloading did not apply the edited script");
        } finally {
            ContactQuestsBatchScript.phase = "";
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "cq_quest_reload", timeoutTicks = 200)
    public static void questReloadKeepsWorldEdits(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:reload/" + player.getUUID(), npc = "CQReload_" + player.getUUID();
        apply(helper, guild(id, npc, 4));
        ContactKubeJSPlugin.editParcelTaskSaved(level, id + "/a/task/0", null, 21, npc + "_world");
        ContactKubeJSPlugin.editQuestTitleSaved(level, id + "/a", "Only here", "en_us");
        QuestGraphSync.INSTANCE.flush();
        var before = task(id + "/a", 0);
        var recorder = new ContactQuestsGraphSyncGameTests.Recorder(player);
        var everyone = ContactQuestsGraphSyncGameTests.players(player);
        everyone.add(player);
        try {
            level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack(), "ftbquests reload");
            var after = (ParcelTask) task(id + "/a", 0);
            helper.assertTrue(after != before && after.getCount() == 21 && after.getTargetAddressee().equals(npc + "_world")
                            && "Only here".equals(((IQuestExtension) (Object) quest(id + "/a")).contactQuests$getTitleOverrides().get("en_us")),
                    "Reloading the quest file dropped this world's own edits: " + after.getCount() + " " + after.getTargetAddressee());
            helper.assertTrue(com.creeperyang.contactquests.data.DataManager.INSTANCE.getParcelTasks().get(after.id) == after
                    && com.creeperyang.contactquests.data.DataManager.parcelReceiver.get(npc + "_world").contains(after.id), "Mail still goes to the old quest objects");
            int sent = recorder.quests();
            QuestGraphSync.INSTANCE.flush();
            helper.assertTrue(recorder.quests() == sent + 1, "Players did not receive the restored edits");
            helper.assertTrue(!Files.readString(ContactQuestsGraphSyncGameTests.chapterFile(after)).contains(npc + "_world"), "A world edit reached the shared quest file");
        } finally {
            everyone.remove(player);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "cq_quest_reload", timeoutTicks = 200)
    public static void keysWorkInEveryScriptCall(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:keys/" + player.getUUID(), npc = "CQKeys_" + player.getUUID();
        apply(helper, guild(id, npc, 4));
        apply(helper, batch -> batch.chapter(id + "/other"));
        var graph = QuestGraphService.INSTANCE;
        var file = ServerQuestFile.INSTANCE;
        var moved = quest(id + "/c");
        helper.assertTrue(graph.getQuest(level, moved.getCodeString()) == moved && graph.getQuest(level, id + "/nobody") == null
                && graph.getTask(level, id + "/a/task/0") == task(id + "/a", 0) && graph.getReward(level, id + "/a/reward/1") instanceof dev.ftb.mods.ftbquests.quest.reward.ItemReward,
                "A key or ID did not find its object");

        // 移动后任务只能出现在新章节里，而且只出现一次；保存再读回也一样。
        helper.assertTrue(graph.moveQuest(level, id + "/c", id + "/other"), "The quest was not moved");
        for (int i = 0; i < 2; i++) {
            var target = graph.getChapter(level, id + "/other");
            helper.assertTrue(target.getQuests().size() == 1 && graph.getChapter(level, id).getQuests().size() == 2 && quest(id + "/c").getChapter() == target,
                    "A moved quest is listed " + target.getQuests().size() + " times in its new chapter");
            QuestGraphSync.INSTANCE.flush();
            file.load();
        }

        var team = file.getOrCreateTeamData(player);
        helper.assertTrue(ContactKubeJSPlugin.blockQuest(team, id + "/a") && ((com.creeperyang.contactquests.bridge.ITeamDataExtension) (Object) team)
                .contactQuests$isQuestBlocked(quest(id + "/a").id), "blockQuest does not accept a key");
        helper.assertTrue(ContactKubeJSPlugin.editParcelTask(id + "/a/task/0", null, 6, null) && ((ParcelTask) task(id + "/a", 0)).getCount() == 6,
                "editParcelTask does not accept a key");
        boolean refused = false;
        try {
            run(level, false, batch -> ContactKubeJSPlugin.editParcelTask(id + "/a/task/0", null, 7, null));
        } catch (IllegalStateException expected) { refused = true; }
        helper.assertTrue(refused && ((ParcelTask) task(id + "/a", 0)).getCount() == 6, "An edit that cannot be undone was allowed in a batch");

        // 编辑器做的任务可以用 ID 接管；删除要连带清掉别处的引用。
        String adopted = quest(id + "/b").getCodeString();
        apply(helper, batch -> batch.quest(id, adopted, Map.of("title", "Adopted")));
        helper.assertTrue(quest(id + "/b").getRawTitle().equals("Adopted") && quest(id + "/b").getTasks().size() == 1, "The adopted quest lost its content");
        expect(helper, run(level, false, batch -> { batch.remove(id + "/other"); batch.remove(id + "/b"); batch.remove(id + "/nobody"); }), 0, 0, 2);
        var rest = quest(id + "/a");
        helper.assertTrue(rest.streamDependencies().findAny().isEmpty() && ((IQuestExtension) (Object) rest).contactQuests$getRules().mutexIds.isEmpty()
                && graph.getChapter(level, id + "/other") == null, "References to removed quests were left behind");
        var reward = (ParcelReward) graph.addReward(level, id + "/a", id + "/a/parcel", "parcel",
                com.creeperyang.contactquests.quest.QuestGraphSettings.INSTANCE.creationData(Map.of("npc", npc, "item", new ItemStack(Items.APPLE, 7), "ender", true)));
        helper.assertTrue(reward.getCount() == 7 && reward.getItem().getCount() == 1 && reward.isEnder() && reward.getTargetAddressee().equals(npc),
                "Shorthand fields do not work in addReward");
        helper.succeed();
    }
}
