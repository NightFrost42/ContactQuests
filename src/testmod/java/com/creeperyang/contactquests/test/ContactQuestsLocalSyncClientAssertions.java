package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin;
import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.creeperyang.contactquests.quest.QuestGraphSync;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbquests.quest.translation.TranslationKey;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

/** 真实客户端：连续随机改动任务，每次都把客户端的任务数据和服务器逐项比对，最后再和整份同步的结果比对。 */
final class ContactQuestsLocalSyncClientAssertions {
    private static final String ROOT = "cqtest:localsync";
    private static final int ROUNDS = 60;
    private static final Random random = new Random(230);

    private static int round = -1, waited, single;
    private static CompletableFuture<Map<String, String>> server;
    private static ClientQuestFile file;
    private static Map<String, String> before;
    private static List<String> log = new ArrayList<>();
    private static QuestScreen book;

    private ContactQuestsLocalSyncClientAssertions() {}

    /** 返回 true 表示已经做完。 */
    static boolean run() {
        var mc = Minecraft.getInstance();
        try {
            if (server == null) {
                if (ClientQuestFile.INSTANCE == null || ClientQuestFile.INSTANCE.selfTeamData == null) return false;
                server = onServer(ContactQuestsLocalSyncClientAssertions::prepare);
                return false;
            }
            if (!server.isDone()) return false;
            var expected = server.get();
            var actual = snapshot(ClientQuestFile.INSTANCE, mc.level.registryAccess());
            if (!expected.equals(actual)) {
                if (++waited < 40) return false;
                throw new IllegalStateException("Round " + round + " (" + String.join(", ", log) + "): " + difference(expected, actual));
            }
            waited = 0;
            if (round == -1) {
                openBook();
            } else if (round < ROUNDS) {
                if (ClientQuestFile.INSTANCE == file) single++;
            } else {
                if (ClientQuestFile.INSTANCE == file) throw new IllegalStateException("The last update did not send every quest");
                if (!actual.equals(before)) throw new IllegalStateException("Sending every quest changed the client: " + difference(before, actual));
                if (single < ROUNDS / 2) throw new IllegalStateException("Only " + single + " of " + ROUNDS + " rounds were sent as single changes");
                pass("matches_full", single + " of " + ROUNDS + " random rounds sent as single changes; every client object, order, text, rule and override equals the server and a full sync");
                mc.setScreen(null);
                return true;
            }
            if (round == 0) checkBook();
            if (round >= 0 && round < 3 && ClientQuestFile.INSTANCE.selfTeamData.getProgress(ClientQuestFile.INSTANCE.getTask(id("progress"))) != 5)
                throw new IllegalStateException("Progress was lost on the client");
            round++;
            file = ClientQuestFile.INSTANCE;
            before = actual;
            log = new ArrayList<>();
            if (round == 0) server = onServer(level -> QuestGraphService.INSTANCE.updateQuest(level, ROOT + "/quest", Map.of("size", 1.5, "description", List.of("Changed while reading"))));
            else if (round < ROUNDS) server = onServer(ContactQuestsLocalSyncClientAssertions::change);
            else server = onServer(level -> QuestGraphSync.INSTANCE.graphChanged(ServerQuestFile.INSTANCE));
            return false;
        } catch (Throwable error) {
            ContactQuestsClientTestController.assertCase("client.local_sync.matches_full", false, error.toString());
            mc.setScreen(null);
            return true;
        }
    }

    private static void pass(String name, String detail) {
        ContactQuestsClientTestController.assertCase("client.local_sync." + name, true, detail);
    }

    private static void openBook() {
        book = new QuestScreen(ClientQuestFile.INSTANCE, null);
        book.openGui();
        book.open(ClientQuestFile.INSTANCE.getQuest(id("quest")), true);
    }

    /** 正在看任务详情时任务被改动，界面不能关掉，也不能跳走。 */
    private static void checkBook() {
        var quest = ClientQuestFile.INSTANCE.getQuest(id("quest"));
        var open = dev.ftb.mods.ftblibrary.util.client.ClientUtils.getCurrentGuiAs(QuestScreen.class);
        boolean kept = open == book && open.getViewedQuest() == quest && ClientQuestFile.INSTANCE == file && quest.getRawDescription().equals(List.of("Changed while reading"));
        ContactQuestsClientTestController.assertCase("client.local_sync.open_book", kept, "An open quest page stays open and shows the change; screen="
                + (open == book) + ", viewed=" + (open == null ? null : open.getViewedQuest()) + ", description=" + quest.getRawDescription());
    }

    private static long id(String name) {
        long value = 0;
        for (var kind : com.creeperyang.contactquests.quest.QuestKeys.Kind.values()) {
            value = com.creeperyang.contactquests.quest.QuestKeys.INSTANCE.stableId(kind, ROOT + "/" + name);
            if (ClientQuestFile.INSTANCE.getBase(value) != null) return value;
        }
        return value;
    }

    private interface Action { void run(ServerLevel level) throws Exception; }

    private static CompletableFuture<Map<String, String>> onServer(Action action) {
        var server = ServerQuestFile.INSTANCE.server;
        return server.submit(() -> {
            try {
                action.run(server.overworld());
                QuestGraphSync.INSTANCE.flush();
                return snapshot(ServerQuestFile.INSTANCE, server.registryAccess());
            } catch (Exception e) {
                throw new IllegalStateException(log + ": " + e, e);
            }
        });
    }

    private static Map<String, Object> parcel(int count) {
        return Map.of("type", "parcel", "npc", "CQLocalSync", "item", "minecraft:apple", "count", count);
    }

    private static void prepare(ServerLevel level) {
        QuestGraphBatch.Companion.run(level, false, batch -> {
            batch.chapter(ROOT, Map.of("title", Map.of("en_us", "Sync", "zh_cn", "同步")));
            batch.chapter(ROOT + "/other", Map.of("title", "Other"));
            batch.quest(ROOT, ROOT + "/quest", Map.of("title", "Reading", "tasks", List.of(
                    Map.of("type", "parcel", "npc", "CQLocalSync", "item", "minecraft:apple", "count", 9, "key", ROOT + "/progress"))));
            for (int i = 0; i < 6; i++) batch.quest(ROOT, ROOT + "/" + i, Map.of("title", Map.of("en_us", "Quest " + i, "zh_cn", "任务 " + i), "tasks", List.of(parcel(i + 1), parcel(i + 2)),
                    "rewards", List.of(Map.of("type", "red_packet", "npc", "CQLocalSync", "item", "2x minecraft:emerald", "text", "Thanks"))));
            return kotlin.Unit.INSTANCE;
        });
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        ServerQuestFile.INSTANCE.getOrCreateTeamData(player).setProgress(QuestGraphService.INSTANCE.getTask(level, ROOT + "/progress"), 5);
    }

    private static <T> T any(List<T> values) { return values.get(random.nextInt(values.size())); }

    /** 随机做一到三项改动。 */
    private static void change(ServerLevel level) {
        var graph = QuestGraphService.INSTANCE;
        for (int step = random.nextInt(3); step >= 0; step--) {
            var quests = new ArrayList<Quest>(graph.listQuests(level, ROOT));
            quests.addAll(graph.listQuests(level, ROOT + "/other"));
            quests.removeIf(quest -> quest.id == graph.getQuest(level, ROOT + "/quest").id);
            int kind = quests.size() < 4 ? 0 : random.nextInt(14);
            var quest = quests.isEmpty() ? null : any(quests);
            String code = quest == null ? "" : quest.getCodeString(), key = ROOT + "/r" + round + "_" + step;
            var tasks = quest == null ? List.<Task>of() : List.copyOf(quest.getTasks());
            log.add(kind + ":" + code);
            switch (kind) {
                case 0 -> {
                    graph.publishQuest(level, ROOT, key, Map.of("title", "New " + key, "subtitle", "Sub", "x", round, "y", step,
                                    "dependencies", quest == null ? List.of() : List.of(code)),
                            List.of(Map.of("type", "parcel", "data", Map.of("npc", "CQLocalSync", "item", "minecraft:bread", "count", 2))),
                            List.of(Map.of("type", "item", "data", Map.of("item", "minecraft:diamond"))));
                    // 旧的编辑接口也会紧接着改刚建好的任务。
                    if (random.nextBoolean()) ContactKubeJSPlugin.editQuestDescription(key, List.of("Later", key), any(List.of("en_us", "zh_cn")));
                    worldTitle(level, key, key);
                    progress(level, graph.getQuest(level, key).getTasks().iterator().next(), 1);
                }
                case 1 -> QuestGraphBatch.Companion.run(level, false, batch -> {
                    // 前一个引用后一个，客户端创建它的时候对方还不存在。
                    batch.quest(ROOT, key + "a", Map.of("title", Map.of("en_us", "First", "zh_cn", "第一"), "dependencies", List.of(key + "b"), "tasks", List.of(parcel(3))));
                    batch.quest(ROOT, key + "b", Map.of("title", "Second", "mutex", List.of(key + "a"), "requiredTags", List.of("CQLocal")));
                    return kotlin.Unit.INSTANCE;
                });
                case 2 -> { if (!tasks.isEmpty()) graph.updateTask(level, any(tasks).getCodeString(), tag("title", "Task " + key)); }
                case 3 -> { if (!tasks.isEmpty() && any(tasks) instanceof com.creeperyang.contactquests.quest.task.ParcelTask parcel) {
                    ContactKubeJSPlugin.editParcelTask(parcel.getCodeString(), null, 1 + random.nextInt(90), null);
                    if (parcel.getCount() > 1) progress(level, parcel, 1 + random.nextInt((int) parcel.getCount() - 1));
                } }
                case 4 -> { if (!tasks.isEmpty() && any(tasks) instanceof com.creeperyang.contactquests.quest.task.ParcelTask parcel)
                        ContactKubeJSPlugin.editParcelTaskSaved(level, parcel.getCodeString(), null, 100 + random.nextInt(90), null); }
                case 5 -> ContactKubeJSPlugin.editQuestTitleSaved(level, code, "World " + key, any(List.of("en_us", "zh_cn")));
                case 6 -> {
                    graph.updateQuest(level, code, Map.of("title", "Title " + key, "subtitle", "", "description", List.of("A", key), "locale", any(List.of("en_us", "zh_cn"))));
                    worldTitle(level, code, key);
                }
                case 7 -> { try {
                    graph.updateQuest(level, code, Map.of("dependencies", List.of(any(quests).getCodeString()), "mutex", List.of(any(quests).getCodeString())));
                } catch (IllegalArgumentException | IllegalStateException circle) { log.add("refused"); } }
                case 8 -> graph.deleteQuest(level, code);
                case 9 -> { if (!tasks.isEmpty()) graph.deleteTask(level, any(tasks).getCodeString()); }
                case 10 -> graph.addTask(level, code, key, "postcard", tag("text", "Hello " + key));
                case 11 -> { if (round % 4 == 0) graph.moveQuest(level, code, quest.getChapter().getCodeString().equals(graph.getChapter(level, ROOT).getCodeString()) ? ROOT + "/other" : ROOT); }
                case 12 -> graph.updateChapter(level, ROOT, Map.of("title", "Chapter " + key, "defaultQuestSize", 1.25));
                default -> { if (!quest.getRewards().isEmpty()) graph.updateReward(level, quest.getRewards().iterator().next().getCodeString(), tag("icon", "minecraft:paper")); }
            }
        }
    }

    /** 同一个 tick 里紧接着写存档文字：它会先发出去，不能被随后的共用文字盖掉。 */
    private static void worldTitle(ServerLevel level, String quest, String text) {
        if (random.nextBoolean()) for (String locale : List.of("en_us", "zh_cn")) ContactKubeJSPlugin.editQuestTitleSaved(level, quest, "World " + text, locale);
    }

    /** 客户端先收到进度，那时它可能还没有这个任务，或者还是旧的数量上限。 */
    private static void progress(ServerLevel level, Task task, long value) {
        ServerQuestFile.INSTANCE.getOrCreateTeamData(level.getServer().getPlayerList().getPlayers().get(0)).setProgress(task, value);
    }

    private static CompoundTag tag(String key, String value) {
        var data = new CompoundTag();
        data.putString(key, value);
        return data;
    }

    private static Map<String, String> snapshot(BaseQuestFile file, HolderLookup.Provider registries) {
        var result = new TreeMap<String, String>();
        var team = file instanceof ServerQuestFile own ? own.getOrCreateTeamData(own.server.getPlayerList().getPlayers().get(0)) : ((ClientQuestFile) file).selfTeamData;
        for (String key : List.of(ROOT, ROOT + "/other")) {
            var chapter = file.getChapter(com.creeperyang.contactquests.quest.QuestKeys.INSTANCE.stableId(com.creeperyang.contactquests.quest.QuestKeys.Kind.CHAPTER, key));
            if (chapter == null) continue;
            add(result, chapter, registries);
            result.put(key + ":quests", codes(chapter.getQuests()));
            for (var quest : chapter.getQuests()) {
                add(result, quest, registries);
                var extension = (IQuestExtension) (Object) quest;
                result.put(quest.getCodeString() + ":rest", codes(quest.getTasks()) + codes(quest.getRewards()) + quest.getDependants().stream().map(object -> object.getCodeString()).sorted().toList()
                        + new TreeMap<>(extension.contactQuests$getTitleOverrides()) + new TreeMap<>(extension.contactQuests$getSubtitleOverrides())
                        + new TreeMap<>(extension.contactQuests$getDescriptionOverrides()));
                quest.getTasks().forEach(task -> {
                    add(result, task, registries);
                    result.put(task.getCodeString() + ":progress", "" + (team == null ? -1 : Math.min(task.getMaxProgress(), team.getProgress(task))));
                });
                quest.getRewards().forEach(reward -> add(result, reward, registries));
            }
        }
        return result;
    }

    private static String codes(java.util.Collection<? extends QuestObjectBase> objects) {
        var result = new ArrayList<String>();
        for (var object : objects) result.add(object.getCodeString());
        return result.toString();
    }

    private static void add(Map<String, String> result, QuestObjectBase object, HolderLookup.Provider registries) {
        if (object.getQuestFile().getBase(object.id) != object) result.put(object.getCodeString() + ":index", "missing");
        var data = new CompoundTag();
        object.writeData(data, registries);
        result.put(object.getCodeString(), object.getClass().getSimpleName() + data);
        // 整份同步只发玩家自己的语言和 en_us，测试客户端用的就是 en_us。
        var texts = new TreeMap<String, String>();
        for (var key : TranslationKey.values()) texts.put(key.name(), "" + object.getQuestFile().getTranslationManager().getEntry(object, "en_us", key));
        result.put(object.getCodeString() + ":texts", texts.toString());
    }

    private static String difference(Map<String, String> expected, Map<String, String> actual) {
        var keys = new TreeSet<>(expected.keySet());
        keys.addAll(actual.keySet());
        keys.removeIf(key -> java.util.Objects.equals(expected.get(key), actual.get(key)));
        if (keys.isEmpty()) return "none";
        String key = keys.first();
        return keys.size() + " difference(s), first " + key + "\n  expected " + expected.get(key) + "\n  actual " + actual.get(key);
    }
}
