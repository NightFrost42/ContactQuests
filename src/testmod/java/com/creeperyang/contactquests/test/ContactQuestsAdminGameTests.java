package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData;
import com.creeperyang.contactquests.config.ChoiceTemplateConfig;
import com.creeperyang.contactquests.config.NpcConfigManager;
import com.creeperyang.contactquests.data.ChoiceRewardSavedData;
import com.creeperyang.contactquests.data.CollectionSavedData;
import com.creeperyang.contactquests.data.MailKind;
import com.creeperyang.contactquests.data.MailOverview;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.data.TaskDeliverySavedData;
import com.creeperyang.contactquests.llm.NpcLlmConfig;
import com.creeperyang.contactquests.llm.NpcLlmSavedData;
import com.creeperyang.contactquests.quest.MutexMode;
import com.creeperyang.contactquests.quest.QuestAudit;
import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.reward.ParcelChoiceReward;
import com.creeperyang.contactquests.quest.reward.ParcelRandomReward;
import com.creeperyang.contactquests.quest.reward.ParcelReward;
import com.creeperyang.contactquests.quest.reward.ParcelRewardBase;
import com.creeperyang.contactquests.quest.reward.PostcardReward;
import com.creeperyang.contactquests.quest.task.ContactTask;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.creeperyang.contactquests.quest.task.PostcardTask;
import com.flechazo.contact.platform.PlatformHelper;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObject;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.*;
import static com.creeperyang.contactquests.test.ContactQuestsQuestBatchGameTests.*;

/** `/contactquests admin validate` 与 `status`：该报的都报，正常的设置不误报，查看本身不改变任何东西。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsAdminGameTests {
    private ContactQuestsAdminGameTests() {}

    private interface Change { void apply(Quest quest) throws Exception; }

    private static final class Messages implements CommandSource {
        final List<String> lines = new ArrayList<>();
        @Override public void sendSystemMessage(Component message) { lines.add(message.getString()); }
        @Override public boolean acceptsSuccess() { return true; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    }

    private static List<QuestAudit.Finding> audit() { return QuestAudit.Companion.run(ServerQuestFile.INSTANCE); }

    @SuppressWarnings("unchecked")
    private static List<QuestObject> dependencies(Quest quest) throws Exception {
        var field = Quest.class.getDeclaredField("dependencies");
        field.setAccessible(true);
        return (List<QuestObject>) field.get(quest);
    }

    private static <T extends Reward> T reward(Quest quest, Class<T> type) {
        return quest.getRewards().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static Map<String, Object> table(Object... rewards) { return Map.of("rewards", List.of(rewards)); }

    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> players(ServerPlayer player) throws Exception {
        var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
        field.setAccessible(true);
        return (List<ServerPlayer>) field.get(player.server.getPlayerList());
    }

    /** 选中命令补全给出的标签就能执行，中文标签也一样。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void tagCommandsSuggestTagsThatWork(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var player = player(level);
        party(player);
        String id = "cqtest:tagcommand/" + player.getUUID(), given = "废矿的传闻 " + player.getUUID(), required = "cq_required_" + player.getUUID();
        apply(helper, batch -> {
            batch.chapter(id);
            batch.quest(id, id + "/a", Map.of("requiredTags", List.of(required),
                    "rewards", List.of(Map.of("type", "postcard", "npc", "CQTags", "text", "Hi", "unlockTags", List.of(given)))));
        });
        var admin = level.getServer().createCommandSourceStack().withSuppressedOutput();
        var dispatcher = level.getServer().getCommands().getDispatcher();
        String command = "contactquests admin tags %s " + player.getScoreboardName() + " ";
        try {
            join(player);
            for (String action : List.of("add", "remove")) for (String tag : List.of(given, required)) {
                String start = command.formatted(action);
                var offered = dispatcher.getCompletionSuggestions(dispatcher.parse(start, admin)).get().getList().stream()
                        .map(com.mojang.brigadier.suggestion.Suggestion::getText).filter(text -> text.contains(tag)).toList();
                helper.assertTrue(offered.size() == 1 && dispatcher.execute(start + offered.get(0), admin) == 1, action + " " + tag + " suggested " + offered);
                var left = dispatcher.getCompletionSuggestions(dispatcher.parse(start, admin)).get().getList().stream().anyMatch(entry -> entry.getText().contains(tag));
                helper.assertTrue(!left, "Still suggested after " + action + ": " + tag);
            }
        } finally {
            leave(player);
        }
        apply(helper, batch -> batch.remove(id));
        helper.succeed();
    }

    /** 让假玩家既能按编号、也能按名字查到。 */
    static void join(ServerPlayer player) throws Exception {
        ContactQuestsReliabilityGameTests.online(player.serverLevel()).put(player.getUUID(), player);
        players(player).add(player);
    }

    private static void leave(ServerPlayer player) throws Exception {
        ContactQuestsReliabilityGameTests.online(player.serverLevel()).remove(player.getUUID());
        players(player).remove(player);
    }

    /** 每个问题单独放在一个同名任务里，名字后面可以用斜杠补充说明。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void everyProblemIsReportedOnItsQuest(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().overworld();
        var player = player(level);
        String id = "cqtest:audit/" + player.getUUID(), npc = "CQAudit_" + player.getUUID();
        var item = Map.<String, Object>of("type", "item", "item", "minecraft:emerald");
        var changes = new LinkedHashMap<String, Change>();
        changes.put("recipient_blank", quest -> ((ContactTask) quest.getTasks().iterator().next()).setTargetAddressee(" "));
        changes.put("sender_blank", quest -> reward(quest, ParcelReward.class).setTargetAddressee(""));
        changes.put("name_spaces", quest -> reward(quest, ParcelReward.class).setTargetAddressee(npc + "_space "));
        changes.put("player_name", quest -> reward(quest, ParcelReward.class).setTargetAddressee(player.getScoreboardName()));
        changes.put("similar_names", quest -> reward(quest, ParcelReward.class).setTargetAddressee(npc.toUpperCase(java.util.Locale.ROOT)));
        changes.put("task_item", quest -> ((ParcelTask) quest.getTasks().iterator().next()).setItemStack(ItemStack.EMPTY));
        changes.put("task_style", quest -> quest.getTasks().stream().filter(PostcardTask.class::isInstance).map(PostcardTask.class::cast)
                .findFirst().orElseThrow().setPostcardStyle("contact:nothing_like_this"));
        changes.put("reward_item", quest -> reward(quest, ParcelReward.class).setItem(ItemStack.EMPTY));
        changes.put("reward_style", quest -> reward(quest, PostcardReward.class).setPostcardStyle("contact:nothing_like_this"));
        changes.put("table_missing", quest -> reward(quest, ParcelRandomReward.class).setTable(null));
        changes.put("table_missing/choice", quest -> reward(quest, ParcelChoiceReward.class).setTable(null));
        changes.put("table_empty", quest -> clear(reward(quest, ParcelRandomReward.class)));
        changes.put("table_weight", quest -> reward(quest, ParcelRandomReward.class).getTable().getWeightedRewards().forEach(entry -> entry.setWeight(0)));
        changes.put("reward_item/table", quest -> ((ParcelReward) reward(quest, ParcelChoiceReward.class).getTable().getWeightedRewards().get(1).getReward()).setItem(ItemStack.EMPTY));
        changes.put("choice_letters", quest -> reward(quest, ParcelChoiceReward.class).setTemplateGroup("cq_no_such_group"));
        changes.put("choice_size", quest -> {
            var table = reward(quest, ParcelChoiceReward.class).getTable();
            while (table.getWeightedRewards().size() <= 128) table.addReward(table.makeWeightedItemReward(new ItemStack(Items.STICK), 1));
        });
        changes.put("choice_type", quest -> {
            var table = reward(quest, ParcelChoiceReward.class).getTable();
            table.addReward(new dev.ftb.mods.ftbquests.quest.loot.WeightedReward(new dev.ftb.mods.ftbquests.quest.reward.XPReward(0, table.getFakeQuest()), 1));
        });
        changes.put("cycle", quest -> dependencies(quest).add(quest(id + "/cycle/3")));
        changes.put("cycle/2", quest -> dependencies(quest).add(quest(id + "/cycle")));
        changes.put("cycle/3", quest -> dependencies(quest).add(quest.getTasks().isEmpty() ? null : quest(id + "/cycle/2").getTasks().iterator().next()));
        changes.put("cycle/chapter", quest -> dependencies(quest).add(quest.getChapter()));
        changes.put("tag_order", quest -> rules(quest).requiredTags.add("CQLateTag " + id));
        changes.put("tag_order/source", quest -> {
            dependencies(quest).add(quest(id + "/tag_order"));
            reward(quest, ParcelReward.class).getUnlockTags().add("CQLateTag " + id);
        });
        changes.put("tag_source", quest -> rules(quest).requiredTags.add("CQNobodyGivesThis"));
        changes.put("mutex_missing", quest -> rules(quest).mutexIds.addAll(List.of("0123456789ABCDEF", quest(id + "/tag_source").getCodeString())));
        changes.put("mutex_self", quest -> rules(quest).mutexIds.add(quest.getCodeString()));
        changes.put("mutex_locked", quest -> {
            dependencies(quest).add(quest(id + "/reward_style"));
            dependencies(quest(id + "/reward_style")).add(quest(id + "/task_style"));
            rules(quest).mutexIds.add(quest(id + "/task_style").getCodeString());
        });
        changes.put("mutex_locked/number", quest -> {
            dependencies(quest).addAll(List.of(quest(id + "/task_style"), quest(id + "/task_item").getTasks().iterator().next()));
            rules(quest).mutexIds.addAll(List.of(quest(id + "/task_style").getCodeString(), quest(id + "/task_item").getCodeString(), quest(id + "/tag_source").getCodeString()));
            rules(quest).mutexMode = MutexMode.NUMBER;
            rules(quest).mutexCount = 2;
        });

        apply(helper, batch -> {
            batch.chapter(id, Map.of("title", "Audit"));
            changes.keySet().forEach(name -> batch.quest(id, id + "/" + name, Map.of("title", name,
                    "tasks", List.of(Map.of("type", "parcel", "npc", npc, "item", "minecraft:coal"), Map.of("type", "postcard", "npc", npc, "style", "stripes")),
                    "rewards", List.of(Map.of("type", "parcel", "npc", npc, "item", "minecraft:bread"), Map.of("type", "postcard", "npc", npc, "style", "stripes"),
                            Map.of("type", "parcel_random", "npc", npc, "tableData", table(item)),
                            Map.of("type", "parcel_choice", "npc", npc, "tableData", table(item, Map.of("type", "parcel", "npc", npc, "item", "minecraft:apple")))))));
        });
        try {
            helper.assertTrue(mine(id).isEmpty(), "Good quests were reported: " + mine(id));
            join(player);
            for (var change : changes.entrySet()) change.getValue().apply(quest(id + "/" + change.getKey()));
            ServerQuestFile.INSTANCE.markDirty();
            com.creeperyang.contactquests.data.DataManager.invalidateTargets();

            var before = state(level);
            var found = mine(id);
            var expected = new TreeMap<String, String>();
            for (String name : changes.keySet()) if (!name.equals("tag_order/source") && !name.matches("cycle/[23]")) expected.put(name, name.split("/")[0]);
            // 圈里的三个任务只报一次，报在哪一个上都可以。
            String cycle = found.keySet().stream().filter(name -> name.matches("cycle(/[23])?")).findFirst().orElse("nothing");
            expected.remove("cycle");
            expected.put(cycle, "cycle");
            helper.assertTrue(found.equals(expected), "Expected " + expected + "\n but found " + found);
            same(helper, before, state(level), "Checking changed the quests");
            for (var finding : audit()) {
                String text = finding.getMessage().getString();
                helper.assertTrue(!text.contains("contactquests.audit") && !text.contains("%s"), "Untranslated finding: " + text);
                if (finding.getQuest() != null && finding.getQuest().getRawTitle().equals(cycle)) {
                    helper.assertTrue(text.contains("cycle → ") && text.contains("cycle/2") && text.contains("cycle/3"), "The circle is not shown: " + text);
                }
            }

            var messages = new Messages();
            var admin = level.getServer().createCommandSourceStack().withSource(messages);
            var dispatcher = level.getServer().getCommands().getDispatcher();
            helper.assertTrue(dispatcher.execute("contactquests admin validate", admin) == 0 && messages.lines.size() == 17
                    && messages.lines.get(16).matches(".*\\d.*") && messages.lines.stream().noneMatch(line -> line.contains("contactquests.")), "Command: " + messages.lines);
        } finally {
            leave(player);
            for (String name : changes.keySet()) dependencies(quest(id + "/" + name)).clear();
            run(level, false, batch -> batch.remove(id));
        }
        helper.succeed();
    }

    private static com.creeperyang.contactquests.quest.QuestRules rules(Quest quest) { return ((IQuestExtension) (Object) quest).contactQuests$getRules(); }

    private static void clear(ParcelRandomReward reward) {
        var table = reward.getTable();
        List.copyOf(table.getWeightedRewards()).forEach(table::removeReward);
    }

    /** 任务名 → 报出的问题；同一任务有多个问题时合在一起。 */
    private static Map<String, String> mine(String chapter) {
        var result = new TreeMap<String, String>();
        for (var finding : audit()) {
            var quest = finding.getQuest();
            if (quest != null && quest.getChapter() == com.creeperyang.contactquests.quest.QuestGraphService.INSTANCE.getChapter(ServerQuestFile.INSTANCE.server.overworld(), chapter)) {
                result.merge(quest.getRawTitle(), finding.getKey(), (a, b) -> a + "+" + b);
            }
        }
        return result;
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void workingQuestsAreNotReported(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().overworld();
        String own = UUID.randomUUID().toString(), id = "cqtest:fine/" + own, npc = "CQFine_" + own;
        String early = "CQEarly " + own, nested = "CQNested " + own;
        try {
            apply(helper, batch -> {
                batch.chapter(id);
                batch.chapter(id + "/later");
                batch.template("choice_reward", Map.of("chapter", id, "key", id + "/choice", "npc", npc, "item", "minecraft:coal"));
                batch.template("unlock_clue", Map.of("chapter", id, "key", id + "/clue", "npc", npc, "item", "minecraft:coal", "letter", "Look north", "clue", "north" + own));
                batch.template("either_or", Map.of("chapter", id, "key", id + "/either", "firstNpc", npc, "firstItem", "minecraft:coal", "secondNpc", npc + "2", "secondItem", "minecraft:stick"));
                // 依赖写在前面、来源写在后面；标签来自奖励表里的包裹；只需完成其中一个前置。
                batch.quest(id, id + "/last", Map.of("title", "last", "dependencies", List.of(id + "/a", id + "/never", id + "/later"), "dependencyRequirement", "one_completed",
                        "requiredTags", List.of(early, "CQNever " + own), "tagMode", "ANY", "mutex", List.of(id + "/never")));
                batch.quest(id, id + "/never", Map.of("title", "never", "requiredTags", List.of(nested)));
                batch.quest(id, id + "/a", Map.of("title", "a", "tasks", List.of(Map.of("type", "red_packet", "npc", npc, "item", "minecraft:gold_ingot"), Map.of("type", "postcard", "npc", npc)), "rewards", List.of(
                        Map.of("type", "parcel", "npc", npc, "item", "minecraft:bread", "unlockTags", List.of(early)),
                        Map.of("type", "parcel_all_table", "npc", npc, "tableData", table(
                                Map.of("type", "parcel", "npc", npc, "item", "minecraft:apple", "weight", 0, "unlockTags", List.of(nested)))))));
                batch.quest(id + "/later", id + "/after", Map.of("title", "after", "dependencies", List.of(id + "/a", id + "/never"), "minRequiredDependencies", 1));
            });
            var found = new HashMap<>(mine(id));
            found.putAll(mine(id + "/later"));
            helper.assertTrue(found.equals(Map.of("last", "tag_source")), "Working quests were reported: " + found);
        } finally {
            run(level, false, batch -> { batch.remove(id); batch.remove(id + "/later"); });
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void configurationProblemsAreReported(GameTestHelper helper) throws Exception {
        var reloads = Map.<String, Runnable>of("npc_config.json", NpcConfigManager.INSTANCE::reload, "npc_llm.json", NpcLlmConfig.INSTANCE::reload,
                "choice_templates.json", ChoiceTemplateConfig.INSTANCE::reload);
        for (var entry : reloads.entrySet()) {
            var path = FMLPaths.CONFIGDIR.get().resolve("contactquests").resolve(entry.getKey());
            entry.getValue().run();
            byte[] original = Files.readAllBytes(path);
            try {
                Files.writeString(path, "{\n  \"a\" 1\n}");
                entry.getValue().run();
                var texts = audit().stream().filter(finding -> finding.getKey().equals("config")).map(finding -> finding.getMessage().getString()).toList();
                helper.assertTrue(texts.size() == 1 && texts.get(0).contains(entry.getKey()) && texts.get(0).contains("line 2"), entry.getKey() + ": " + texts);
            } finally {
                Files.write(path, original);
                entry.getValue().run();
            }
        }
        helper.assertTrue(audit().stream().noneMatch(finding -> finding.getKey().equals("config")), "A repaired file is still reported");

        var previous = NpcLlmConfig.INSTANCE.current();
        String npc = "CQAuditAi_" + UUID.randomUUID();
        try {
            var provider = new NpcLlmConfig.Provider("openai_compatible", "https://example.invalid/v1", "CQ_AUDIT_NOT_SET", "test", "default", 30, 1024, List.of("publish_quest"));
            var speaker = new NpcLlmConfig.Npc(true, "remote", "A test.", "player", 12, "", "", List.of("publish_quest"), "cqtest:no/such_chapter");
            NpcLlmConfig.INSTANCE.configure(new NpcLlmConfig.Config(true, Map.of("remote", provider), Map.of(npc, speaker)));
            var texts = audit().stream().filter(finding -> finding.getKey().startsWith("ai_")).collect(Collectors.toMap(QuestAudit.Finding::getKey, finding -> finding.getMessage().getString()));
            helper.assertTrue(texts.keySet().equals(java.util.Set.of("ai_key", "ai_chapter")) && texts.values().stream().allMatch(text -> text.contains(npc))
                    && texts.get("ai_key").contains("CQ_AUDIT_NOT_SET") && texts.get("ai_chapter").contains("cqtest:no/such_chapter"), "AI problems: " + texts);
        } finally {
            NpcLlmConfig.INSTANCE.configure(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void statusExplainsWhereMailIsStuck(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().overworld();
        var registries = level.registryAccess();
        var player = player(level);
        var other = player(level);
        var team = party(player);
        UUID me = player.getUUID();
        String npc = "CQStatus_" + me;
        var quest = quest(level, "status" + me);
        var task = task(level, quest, me.toString(), 8);
        task.setTargetAddressee(npc);
        com.creeperyang.contactquests.data.DataManager.invalidateTargets();

        var tasks = new TaskDeliverySavedData();
        tasks.addParcel(player, task.id, 200, npc, 3, team.getId());
        tasks.addParcel(player, task.id, 200, npc, 1, team.getId());
        tasks.addParcel(player, task.id, 400, npc, 2, team.getId());
        tasks.addParcel(player, 12345L, 200, npc, 2, team.getId());
        tasks.addParcel(other, task.id, 200, npc, 1, other.getUUID());
        tasks = ContactQuestsTestUtil.roundTrip(tasks, registries, tag -> tag.getList("PendingParcels", Tag.TAG_COMPOUND).getCompound(1).putBoolean("blocked", true));
        var rewards = new RewardDeliverySavedData();
        for (int i = 0; i < 4; i++) rewards.addPendingReward(me, new ItemStack(Items.DIAMOND), 100, npc, team.getId());
        rewards = ContactQuestsTestUtil.roundTrip(rewards, registries, tag -> {
            var list = tag.getList("PendingRewards", Tag.TAG_COMPOUND);
            list.getCompound(1).putString("state", "UNBOUND");
            list.getCompound(2).putString("state", "UNBOUND");
            list.getCompound(3).putString("state", "FULL");
        });
        var queue = new KubeJSMailQueueSavedData();
        queue.addMail(player, npc, List.of(new ItemStack(Items.DIAMOND)), 0, false, false);
        queue.addMail(player, npc, List.of(new ItemStack(Items.DIAMOND)), 300, false, false);
        queue.addMail(player, npc + " gone", List.of(new ItemStack(Items.DIAMOND)), 300, false, false);
        var stored = new CollectionSavedData();
        stored.addItemsSilent(player, npc, List.of(new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.COAL, 7)));
        stored.addItemsSilent(other, npc, List.of(new ItemStack(Items.COAL, 30)));
        var talks = new NpcLlmSavedData();
        var talk = talks.conversation(npc, team.getId(), me, "player");
        talk.setFailures(3);
        talk.getKeptItems().add(new ItemStack(Items.GOLD_INGOT, 2));
        talk.getInbox().add(new NpcLlmSavedData.Mail(UUID.randomUUID(), me, "a private letter", List.of()));

        var old = new LinkedHashMap<String, SavedData>();
        old.put("contactquests_deliveries", TaskDeliverySavedData.Companion.get(level));
        old.put("contactquests_pending_rewards", RewardDeliverySavedData.Companion.get(level));
        old.put("contactquests_kubejs_mail_queue", KubeJSMailQueueSavedData.Companion.get(level));
        old.put("contactquests_choice_requests", ChoiceRewardSavedData.Companion.get(level));
        old.put("contactquests_collection_data", CollectionSavedData.Companion.get(level));
        old.put("contactquests_npc_llm", NpcLlmSavedData.Companion.get(level));
        var storage = level.getDataStorage();
        var near = helper.absolutePos(new BlockPos(1, 2, 1));
        try {
            storage.set("contactquests_deliveries", tasks);
            storage.set("contactquests_pending_rewards", rewards);
            storage.set("contactquests_kubejs_mail_queue", queue);
            storage.set("contactquests_choice_requests", new ChoiceRewardSavedData());
            storage.set("contactquests_collection_data", stored);
            storage.set("contactquests_npc_llm", talks);
            var request = new ChoiceRewardSavedData.Request(UUID.randomUUID(), me, team.getId(), 1, 0, 0, "", npc, "", "a private letter",
                    false, 50, false, ItemStack.EMPTY, false, false);
            inFlight(level).put(request.getToken(), request);
            var saved = snapshot(level);

            var mine = new MailOverview(level.getServer(), me);
            String counts = mine.getCounts().toString();
            helper.assertTrue(counts.equals("{TASK={ON_THE_WAY=2, LOCKED=1, TASK_REMOVED=1}, REWARD={ON_THE_WAY=1, UNBOUND=2, FULL=1}, "
                    + "NPC={ON_THE_WAY=1, OFFLINE=1, NPC_REMOVED=1}, CHOICE={CONFIRMING=1}}"), "Wrong counts: " + counts);
            helper.assertTrue(mine.getHoldups().size() == 6 && mine.getHoldups().get(new MailOverview.Holdup(me, MailKind.REWARD, MailOverview.Reason.UNBOUND)) == 2,
                    "Wrong reasons: " + mine.getHoldups());
            helper.assertTrue(mine.getStored().equals(Map.of(npc, 14)) && mine.getConversations().size() == 1 && mine.getMailboxes().isEmpty(), "Wrong storage: " + mine.getStored());
            var all = new MailOverview(level.getServer(), null);
            helper.assertTrue(all.getCounts().get(MailKind.TASK).get(MailOverview.Reason.ON_THE_WAY) == 3 && all.getStored().equals(Map.of(npc, 44)), "Wrong totals: " + all.getCounts());

            var messages = new Messages();
            var admin = level.getServer().createCommandSourceStack().withSource(messages);
            var dispatcher = level.getServer().getCommands().getDispatcher();
            helper.assertTrue(dispatcher.execute("contactquests admin status", admin) == 1, "The command failed: " + messages.lines);
            String text = String.join("\n", messages.lines);
            helper.assertTrue(!text.contains("contactquests.command") && !text.contains("contactquests.status") && !text.contains("%s") && !text.contains("private")
                    && !text.toLowerCase(java.util.Locale.ROOT).contains("diamond") && text.contains(npc + " ×3"), "Unclear or leaking status: " + text);
            messages.lines.clear();
            helper.assertTrue(dispatcher.execute("contactquests admin status CQ_never_seen", admin) == 0 && messages.lines.size() == 1, "Unknown player: " + messages.lines);

            // 上线后不再是“等玩家上线”；邮箱记录指向没有邮箱的方块时要说出来，没加载的区块不去加载。
            join(player);
            messages.lines.clear();
            PlatformHelper.setMailboxData(team.getId(), level.dimension(), near);
            helper.assertTrue(dispatcher.execute("contactquests admin status \"" + player.getScoreboardName() + "\"", admin) == 1
                    && messages.lines.get(0).contains(player.getScoreboardName()), "Named player: " + messages.lines);
            var here = new MailOverview(level.getServer(), me);
            helper.assertTrue(!here.getCounts().get(MailKind.NPC).containsKey(MailOverview.Reason.OFFLINE)
                    && here.getMailboxes().equals(Map.of(team, MailOverview.Mailbox.MISMATCH)), "Wrong mailbox: " + here.getMailboxes());
            PlatformHelper.removeMailboxData(GlobalPos.of(level.dimension(), near));
            var far = new BlockPos(20_000_000, 64, 20_000_000);
            PlatformHelper.setMailboxData(team.getId(), level.dimension(), far);
            helper.assertTrue(new MailOverview(level.getServer(), me).getMailboxes().equals(Map.of(team, MailOverview.Mailbox.UNLOADED)) && !level.hasChunkAt(far),
                    "The status loaded a chunk or guessed");
            PlatformHelper.removeMailboxData(GlobalPos.of(level.dimension(), far));
            helper.assertTrue(snapshot(level).equals(saved), "Looking at the mail changed it");
        } finally {
            leave(player);
            old.forEach(storage::set);
        }
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, ChoiceRewardSavedData.Request> inFlight(ServerLevel level) throws Exception {
        var field = ChoiceRewardSavedData.class.getDeclaredField("inFlight");
        field.setAccessible(true);
        return (Map<UUID, ChoiceRewardSavedData.Request>) field.get(ChoiceRewardSavedData.Companion.get(level));
    }

    private static String snapshot(ServerLevel level) {
        var registries = level.registryAccess();
        return List.of(TaskDeliverySavedData.Companion.get(level), RewardDeliverySavedData.Companion.get(level), KubeJSMailQueueSavedData.Companion.get(level),
                CollectionSavedData.Companion.get(level), NpcLlmSavedData.Companion.get(level)).stream()
                .map(data -> ((SavedData) data).save(new net.minecraft.nbt.CompoundTag(), registries).toString()).collect(Collectors.joining("\n"));
    }
}
