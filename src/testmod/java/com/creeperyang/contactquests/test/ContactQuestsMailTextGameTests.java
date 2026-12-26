package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.config.*;
import com.creeperyang.contactquests.data.*;
import com.creeperyang.contactquests.quest.task.*;
import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import com.flechazo.contact.common.component.ContactDataComponents;
import com.flechazo.contact.common.item.PostcardItem;
import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbquests.quest.*;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

/** Normal mail/text paths observed independently from their replacement implementation. */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsMailTextGameTests {
    private static ServerPlayer player(ServerLevel level) {
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "CQText"));
        ((dev.ftb.mods.ftbteams.data.TeamManagerImpl) FTBTeamsAPI.api().getManager())
                .playerLoggedIn(null, player.getUUID(), player.getScoreboardName());
        return player;
    }
    private static List<ItemStack> buffered(ServerPlayer player) throws Exception {
        var field = RewardDistributionManager.class.getDeclaredField("buffer"); field.setAccessible(true);
        List<ItemStack> contents = new ArrayList<>();
        for (var entry : ((Map<?, ?>) field.get(RewardDistributionManager.INSTANCE)).entrySet()) {
            var owner = entry.getKey().getClass().getDeclaredMethod("getPlayerId"); owner.setAccessible(true);
            if (!player.getUUID().equals(owner.invoke(entry.getKey()))) continue;
            for (var list : ((Map<?, ?>) entry.getValue()).values()) contents.addAll((List<ItemStack>) list);
        }
        return contents;
    }
    /** 没写标题的任务和奖励，服务器发出的提示里也要有看得懂的名字，不能是语言键。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void untitledMailHasReadableNames(GameTestHelper helper) {
        String id = "cqtest:names/" + UUID.randomUUID();
        var mail = new ArrayList<Map<String, Object>>();
        for (String type : List.of("parcel", "red_packet")) mail.add(Map.of("type", type, "npc", "CQNames", "item", "minecraft:coal"));
        mail.add(Map.of("type", "postcard", "npc", "CQNames", "text", "Hello"));
        var rewards = new ArrayList<>(mail);
        for (String type : List.of("parcel_random", "parcel_all_table", "parcel_choice")) {
            rewards.add(Map.of("type", type, "npc", "CQNames", "tableData", Map.of("rewards", List.of(Map.of("item", "minecraft:apple")))));
        }
        ContactQuestsQuestBatchGameTests.apply(helper, batch -> {
            batch.chapter(id);
            batch.quest(id, id + "/a", Map.of("tasks", mail, "rewards", rewards));
        });
        var quest = ContactQuestsQuestBatchGameTests.quest(id + "/a");
        var objects = new ArrayList<dev.ftb.mods.ftbquests.quest.QuestObjectBase>(quest.getTasks());
        objects.addAll(quest.getRewards());
        helper.assertTrue(objects.size() == 9, "Unexpected quest: " + objects.size());
        for (var object : objects) {
            String name = com.creeperyang.contactquests.quest.QuestTexts.INSTANCE.name(object).getString();
            helper.assertTrue(!name.isBlank() && !name.contains("contactquests.") && !name.contains("ftbquests."),
                    object.getClass().getSimpleName() + " is shown as " + name);
        }
        ContactQuestsQuestBatchGameTests.apply(helper, batch -> batch.remove(id));
        helper.succeed();
    }

    /** 没有写过回信的 NPC 用自带的句子：跟随玩家的语言，并说明东西是退回了还是收着了。旧配置里的 Hello World! 也一样。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void defaultRepliesFollowThePlayersLanguage(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var store = CollectionSavedData.Companion.get(level);
        helper.assertTrue(new MessageData().getText().equals("<default>"), "New NPCs do not use the built-in reply: " + new MessageData().getText());
        var letter = PostcardItem.setText(PostcardItem.getPostcard(ResourceLocation.parse("contact:default"), false), "Hi");
        var seen = new java.util.HashSet<String>();
        for (String language : List.of("zh_cn", "en_us")) for (String text : List.of("<default>", "Hello World!")) {
            for (var type : List.of(ErrorSolveType.NOW, ErrorSolveType.SAVE, ErrorSolveType.DISCARD)) for (var mail : List.of(new ItemStack(Items.DIRT), letter)) {
                var player = player(level);
                speak(player, language);
                String npc = "CQDefault_" + player.getUUID();
                NpcConfigManager.INSTANCE.syncWithQuests(Set.of(npc), Set.of(), Set.of(), Set.of());
                var rule = rule(StyleType.SPECIFIC, text);
                rule.setReturnType(type);
                var config = NpcConfigManager.INSTANCE.getNpcData(npc);
                config.getErrorSolve().clear();
                config.getErrorSolve().add(rule);
                store.addItems(player, npc, List.of(mail.copy()));
                var replies = buffered(player).stream().filter(stack -> stack.getItem() instanceof PostcardItem).map(PostcardItem::getText).filter(reply -> !reply.equals("Hi")).toList();
                String when = language + " " + type + " " + mail + ": " + replies;
                helper.assertTrue(replies.size() == 1, "Expected one reply for " + when);
                String reply = replies.get(0);
                helper.assertTrue(!reply.contains("Hello") && !reply.contains("<") && reply.codePoints().anyMatch(c -> c > 0x2E80) == language.equals("zh_cn"), "Wrong reply for " + when);
                seen.add(reply);
            }
        }
        // 退回、收着各有寄物品和寄信两种说法，丢弃只有一种；两种语言各一套。
        helper.assertTrue(seen.size() == 10, "Replies do not say what happened to the mail: " + seen);
        helper.succeed();
    }

    /** 假玩家不接受客户端发来的设置，所以直接写入。 */
    static void speak(net.minecraft.server.level.ServerPlayer player, String language) throws Exception {
        var field = net.minecraft.server.level.ServerPlayer.class.getDeclaredField("language");
        field.setAccessible(true);
        field.set(player, language);
    }

    /** Windows 上，正被其他程序打开的文件不能替换。杀毒软件常常这样占用刚写过的文件，等一下再写就行。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void configFilesInUseAreWrittenAfterAMoment(GameTestHelper helper) throws Exception {
        var file = java.nio.file.Files.createTempFile("cq-config", ".json");
        var opened = new java.io.RandomAccessFile(file.toFile(), "r");
        var release = new Thread(() -> {
            try { Thread.sleep(70); opened.close(); } catch (Exception e) { throw new IllegalStateException(e); }
        });
        release.start();
        com.creeperyang.contactquests.config.ConfigFiles.INSTANCE.replace(file, "{}".getBytes());
        release.join();
        helper.assertTrue(java.nio.file.Files.readString(file).equals("{}"), "The file was not written");
        java.nio.file.Files.delete(file);
        helper.succeed();
    }

    private static ErrorSolveData rule(StyleType style, String template) {
        var rule = new ErrorSolveData(); rule.setReturnType(ErrorSolveType.NOW); rule.setStyleType(style);
        rule.setStyle("contact:creeper");
        rule.setMessage(new ArrayList<>(List.of(new MessageData(template, "contact:creeper", false, 1))));
        return rule;
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void collectionReplyResolvesRealItemsAndRejectsOutOfRangeTemplates(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld(); var player = player(level);
        var store = CollectionSavedData.Companion.get(level); String npc = "CQText_" + player.getUUID();
        NpcConfigManager.INSTANCE.syncWithQuests(Set.of(npc), Set.of(), Set.of(), Set.of());
        var config = NpcConfigManager.INSTANCE.getNpcData(npc);
        config.getErrorSolve().clear(); config.getErrorSolve().add(rule(StyleType.SPECIFIC,
                "<item_1_name>=<item_1_count>; <item_2_name>=<item_2_count>; total=<total_count>/<total_types>; visit=<trigger_count>"));
        var apples = new ItemStack(Items.APPLE, 3); var dirt = new ItemStack(Items.DIRT, 2);
        apples.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Travel $1 \\ apples"));
        store.addItems(player, npc, List.of(apples, dirt));
        var result = buffered(player);
        var cards = result.stream().filter(s -> s.getItem() instanceof PostcardItem).toList();
        // The existing real Rhino fixture appends this independently fixed suffix to every NPC reply.
        String expected = apples.getHoverName().getString() + "=3; " + dirt.getHoverName().getString() + "=2; total=5/2; visit=1|npc_reply";
        helper.assertTrue(cards.size() == 1 && PostcardItem.getText(cards.getFirst()).equals(expected)
                        && npc.equals(cards.getFirst().get(ContactDataComponents.POSTCARD_SENDER.get()))
                        && ResourceLocation.parse("contact:creeper").equals(cards.getFirst().get(ContactDataComponents.POSTCARD_STYLE_ID.get()))
                        && result.stream().filter(s -> s.is(Items.APPLE)).mapToInt(ItemStack::getCount).sum() == 3
                        && result.stream().filter(s -> s.is(Items.DIRT)).mapToInt(ItemStack::getCount).sum() == 2,
                "Real NOW reply lost item name/count/total/visit, SPECIFIC style, sender or exact returned attachments: "
                        + result.stream().map(s -> s.save(level.registryAccess()).toString()).toList());
        for (String invalid : List.of("<item_0_name>", "<item_3_count>", "<item_999999999999999999_name>")) {
            var other = player(level); String invalidNpc = "CQBadText_" + other.getUUID();
            NpcConfigManager.INSTANCE.syncWithQuests(Set.of(invalidNpc), Set.of(), Set.of(), Set.of());
            var invalidConfig = NpcConfigManager.INSTANCE.getNpcData(invalidNpc);
            invalidConfig.getErrorSolve().clear(); invalidConfig.getErrorSolve().add(rule(StyleType.SPECIFIC, invalid));
            store.addItems(other, invalidNpc, List.of(new ItemStack(Items.APPLE, 2)));
            var invalidCards = buffered(other).stream().filter(s -> s.getItem() instanceof PostcardItem).toList();
            helper.assertTrue(invalidCards.size() == 1 && PostcardItem.getText(invalidCards.getFirst()).equals("Error: No valid message"),
                    "Out-of-range or overflowing item placeholder did not choose its fixed error reply: " + invalid);
        }
        var blank = new MessageData("line one\\n第二行", "", true, 1);
        var defaultCard = store.generatePostcard(npc, rule(StyleType.SPECIFIC, "unused"), blank);
        helper.assertTrue(ResourceLocation.parse("contact:default").equals(defaultCard.get(ContactDataComponents.POSTCARD_STYLE_ID.get()))
                        && PostcardItem.getText(defaultCard).equals("line one\n第二行")
                        && defaultCard.getItem() != cards.getFirst().getItem(),
                "Blank SPECIFIC style did not use Contact's default, preserve newlines or use the real ender postcard");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void collectionLegacyDataCreatesIndependentPlayerCopies(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var entry = new CompoundTag(); entry.putString("name", "CQLegacyText"); entry.putInt("count", 6);
        var items = new ListTag(); items.add(new ItemStack(Items.DIAMOND, 4).save(level.registryAccess())); entry.put("itemStacks", items);
        var legacyList = new ListTag(); legacyList.add(entry); var root = new CompoundTag(); root.put("collectionDataList", legacyList);
        var load = CollectionSavedData.Companion.getClass().getDeclaredMethod("load", CompoundTag.class, HolderLookup.Provider.class);
        load.setAccessible(true); var store = (CollectionSavedData) load.invoke(CollectionSavedData.Companion, root, level.registryAccess());
        var a = UUID.randomUUID(); var b = UUID.randomUUID();
        var beforeLegacyQuery = store.save(new CompoundTag(), level.registryAccess());
        boolean dirtyBeforeQuery = store.isDirty();
        helper.assertTrue(store.getTriggerCountByName("CQLegacyText") == 6 && store.getTriggerCountByName("missing") == 0
                        && store.isDirty() == dirtyBeforeQuery
                        && beforeLegacyQuery.equals(store.save(new CompoundTag(), level.registryAccess())),
                "Public legacy name-only count query changed data or did not return exact present/absent values");
        helper.assertTrue(store.getTriggerCount(a, "CQLegacyText") == 6 && store.getStacks(a, "CQLegacyText").getFirst().getCount() == 4,
                "Legacy data was not available to its first player");
        store.getStacks(a, "CQLegacyText").getFirst().setCount(99);
        helper.assertTrue(store.getStacks(b, "CQLegacyText").getFirst().getCount() == 4,
                "Legacy getter leaked a mutable shared stack");
        store.setTriggerCount(a, "CQLegacyText", 7); store.getStacks(a, "CQLegacyText").getFirst().setCount(1);
        store.setTriggerCount(b, "CQLegacyText", 8);
        var restored = ContactQuestsTestUtil.roundTrip(store, level.registryAccess());
        helper.assertTrue(restored.getTriggerCount(a, "CQLegacyText") == 7 && restored.getStacks(a, "CQLegacyText").getFirst().getCount() == 1
                        && restored.getTriggerCount(b, "CQLegacyText") == 8 && restored.getStacks(b, "CQLegacyText").getFirst().getCount() == 4
                        && restored.getTriggerCountByName("CQLegacyText") == 6 && restored.getTriggerCountByName("missing") == 0
                        && restored.getStacks(UUID.randomUUID(), "CQLegacyText").getFirst().getCount() == 4,
                "Player migration or save/reload changed another player's copy or the untouched legacy fallback");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void taskTextUsesTeamSizeAndPersistentCacheBeforeTemplates(GameTestHelper helper) {
        var level = helper.getLevel().getServer().overworld(); var player = player(level); var file = ServerQuestFile.INSTANCE;
        var chapter = new Chapter(file.newID(), file, file.getDefaultChapterGroup(), "cq_text_" + player.getUUID());
        file.getDefaultChapterGroup().addChapter(chapter); var quest = new Quest(file.newID(), chapter); chapter.addQuest(quest);
        var card = new PostcardTask(file.newID(), quest); card.setPostcardText("<player_name>|<team_name>|<team_size>"); quest.addTask(card);
        var red = new RedPacketTask(file.newID(), quest); red.setBlessing("<player_name>|<team_name>|<team_size>"); quest.addTask(red);
        ContactQuestsTestUtil.refreshIndex(file);
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayer(player).orElseThrow(); var data = file.getOrCreateTeamData(team);
        String expected = player.getName().getString() + "|" + data.getName() + "|" + team.getMembers().size();
        helper.assertTrue(card.getResolvedText(data, player).equals(expected) && red.getResolvedText(data, player).equals(expected),
                "Normal server text failed to resolve player/team names and team size");
        var ext = (ITeamDataExtension) data; ext.contactQuests$setPostcardText(card.getId(), "cached postcard\n原样");
        ext.contactQuests$setRedPacketBlessing(red.getId(), "cached blessing\n原样");
        helper.assertTrue(card.getResolvedText(data, player).equals("cached postcard\n原样")
                        && red.getResolvedText(data, player).equals("cached blessing\n原样"), "Team cache did not take precedence");
        var restored = new TeamData(team.getId(), file, data.getName()); restored.deserializeNBT(data.serializeNBT());
        helper.assertTrue(card.getResolvedText(restored, player).equals("cached postcard\n原样")
                        && red.getResolvedText(restored, player).equals("cached blessing\n原样")
                        && card.getResolvedText(null, null).equals(card.getPostcardText())
                        && red.getResolvedText(null, null).equals(red.getBlessing()), "Persistent cache or absent-context fallback changed text");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void collectionLargeStacksSaveAndReturnExactlyOnce(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var player = player(level);
        var id = player.getUUID();
        var npc = "CQStack_" + id;
        NpcConfigManager.INSTANCE.syncWithQuests(Set.of(npc), Set.of(), Set.of(), Set.of());
        var config = NpcConfigManager.INSTANCE.getNpcData(npc);
        var policy = rule(StyleType.SPECIFIC, "<item_1_count>/<item_2_count>/<total_types>/<total_count>");
        policy.setReturnType(ErrorSolveType.WITHREWARDS);
        config.getErrorSolve().clear();
        config.getErrorSolve().add(policy);
        var store = new CollectionSavedData();
        var special = new ItemStack(Items.STONE, 3);
        special.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("marked"));
        for (int i = 0; i < 2; i++) {
            store.addItems(player, npc, List.of(new ItemStack(Items.STONE, 64), new ItemStack(Items.ENDER_PEARL, 16),
                    new ItemStack(Items.IRON_PICKAXE), special));
        }
        var saved = ContactQuestsTestUtil.roundTrip(store, level.registryAccess());
        var stacks = saved.getStacks(id, npc);
        helper.assertTrue(stacks.size() == 7 && stacks.stream().allMatch(s -> s.getCount() <= s.getMaxStackSize())
                && stacks.stream().filter(s -> ItemStack.isSameItemSameComponents(s, special)).mapToInt(ItemStack::getCount).sum() == 6
                && special.getCount() == 3 && saved.getTriggerCount(id, npc) == 2, "Stash lost legal splits, components or mail count");
        saved.returnReward(player, npc);
        saved.returnReward(player, npc);
        var result = buffered(player);
        var cards = result.stream().filter(s -> s.getItem() instanceof PostcardItem).toList();
        helper.assertTrue(cards.size() == 1 && PostcardItem.getText(cards.getFirst()).equals("128/32/4/168|npc_reply")
                && result.stream().filter(s -> s.is(Items.STONE)).mapToInt(ItemStack::getCount).sum() == 134
                && result.stream().filter(s -> s.is(Items.ENDER_PEARL)).mapToInt(ItemStack::getCount).sum() == 32
                && result.stream().filter(s -> s.is(Items.IRON_PICKAXE)).count() == 2
                && ContactQuestsTestUtil.roundTrip(saved, level.registryAccess()).getStacks(id, npc).isEmpty(),
                "Split changed logical placeholders, lost items or duplicated a claim");
        policy.setReturnType(ErrorSolveType.SAVE);
        for (int count : new int[]{64, 99, 100, 128, 256}) {
            store.setStacks(id, npc, List.of());
            store.addItems(player, npc, List.of(new ItemStack(Items.STONE, count)));
            var roundTrip = ContactQuestsTestUtil.roundTrip(store, level.registryAccess()).getStacks(id, npc);
            helper.assertTrue(roundTrip.stream().allMatch(s -> s.getCount() <= 64)
                    && roundTrip.stream().mapToInt(ItemStack::getCount).sum() == count, "SAVE count " + count);
        }
        // Scripts can still mutate the public stash after insertion.
        store.setStacks(id, npc, List.of(special));
        store.getStacks(id, npc).getFirst().setCount(128);
        var repaired = ContactQuestsTestUtil.roundTrip(store, level.registryAccess()).getStacks(id, npc);
        helper.assertTrue(repaired.size() == 2 && repaired.stream().allMatch(s -> s.getCount() == 64
                && ItemStack.isSameItemSameComponents(s, special)), "Save did not handle a mutated oversized stack");
        helper.succeed();
    }

    /** 手工改完还没 /reload，就在游戏里用了新的 NPC：两边都要留下。文件被别的程序占着时，稍后补上。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void npcConfigMergesManualEditsAndWaitsForBusyFiles(GameTestHelper helper) throws Exception {
        helper.assertTrue(Boolean.getBoolean("contactquests.test.server"), "Requires the isolated test server");
        var dir = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("contactquests");
        var path = dir.resolve("npc_config.json");
        var backup = dir.resolve("npc_config.json.bak");
        var original = java.nio.file.Files.readAllBytes(path);
        var previousBackup = java.nio.file.Files.exists(backup) ? java.nio.file.Files.readAllBytes(backup) : null;
        var config = NpcConfigManager.INSTANCE;
        try {
            java.nio.file.Files.writeString(path, "{\"ReviewNpc\":{\"deliveryTime\":275}}");
            config.reload();
            java.nio.file.Files.writeString(path, "{\"ReviewNpc\":{\"deliveryTime\":300},\"ByHand\":{\"deliveryTime\":40}}");
            config.syncWithQuests(Set.of("NewNpc"), Set.of(), Set.of(), Set.of());
            helper.assertTrue(config.getProblem() == null && config.getAllNpcNames().equals(Set.of("ReviewNpc", "ByHand", "NewNpc"))
                    && config.getNpcData("ReviewNpc").getDeliveryTime() == 300, "In memory: " + config.getAllNpcNames() + ", " + config.getProblem());
            config.reload();
            helper.assertTrue(config.getAllNpcNames().equals(Set.of("ReviewNpc", "ByHand", "NewNpc")) && config.getNpcData("ByHand").getDeliveryTime() == 40, "On disk: " + config.getAllNpcNames());

            // Windows 上打开着的文件换不掉；别的系统不受影响，第一次就能写完。
            boolean busy;
            try (var open = new java.io.FileInputStream(path.toFile())) {
                config.syncWithQuests(Set.of("LateNpc"), Set.of(), Set.of(), Set.of());
                busy = !config.getAllNpcNames().contains("LateNpc");
                if (busy) config.retrySync();
                helper.assertTrue(config.getProblem() == null, "Gave up at once: " + config.getProblem());
                if (busy) config.syncWithQuests(Set.of("LaterNpc"), Set.of(), Set.of(), Set.of());
            }
            config.retrySync();
            config.syncWithQuests(Set.of("LaterNpc"), Set.of(), Set.of(), Set.of());
            config.reload();
            helper.assertTrue(config.getAllNpcNames().equals(Set.of("ReviewNpc", "ByHand", "NewNpc", "LateNpc", "LaterNpc")), "After waiting (busy " + busy + "): " + config.getAllNpcNames());
            helper.assertTrue(busy || !System.getProperty("os.name").startsWith("Windows"), "The file was not busy, so nothing was tested");
        } finally {
            java.nio.file.Files.write(path, original);
            if (previousBackup == null) java.nio.file.Files.deleteIfExists(backup);
            else java.nio.file.Files.write(backup, previousBackup);
            config.reload();
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void invalidNpcConfigSurvivesQuestSyncAndRecovers(GameTestHelper helper) throws Exception {
        helper.assertTrue(Boolean.getBoolean("contactquests.test.server"), "Requires the isolated test server");
        var dir = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("contactquests");
        var path = dir.resolve("npc_config.json");
        var backup = dir.resolve("npc_config.json.bak");
        var original = java.nio.file.Files.readAllBytes(path);
        var previousBackup = java.nio.file.Files.exists(backup) ? java.nio.file.Files.readAllBytes(backup) : null;
        var config = NpcConfigManager.INSTANCE;
        try {
            var valid = "{\"ReviewNpc\":{\"deliveryTime\":275}}";
            java.nio.file.Files.writeString(path, valid);
            config.reload();
            for (String broken : List.of("{\"Unfinished\":{", "null", "", "{\"npc\":null}", "[]", "{} {}", "{npc:{}}",
                    "{\"npc\":{\"errorSolve\":[{\"message\":[null]}]}}",
                    "{\"npc\":{\"errorSolve\":[{\"returnType\":\"Typo\"}]}}")) {
                java.nio.file.Files.writeString(path, broken);
                config.reload();
                config.syncWithQuests(Set.of("NewNpc"), Set.of(), Set.of(), Set.of());
                boolean blocked = false;
                try { config.removeUnusedNpcs(Set.of()); } catch (IllegalStateException expected) { blocked = true; }
                helper.assertTrue(blocked && java.nio.file.Files.readString(path).equals(broken)
                        && config.getNpcData("ReviewNpc").getDeliveryTime() == 275
                        && !config.getAllNpcNames().contains("NewNpc"), "Invalid reload clobbered disk or live settings");
            }
            java.nio.file.Files.writeString(path, valid);
            config.reload();
            java.nio.file.Files.writeString(path, "{");
            config.syncWithQuests(Set.of("NewNpc"), Set.of(), Set.of(), Set.of());
            helper.assertTrue(java.nio.file.Files.readString(path).equals("{") && !config.getAllNpcNames().contains("NewNpc"),
                    "A manual edit between load and sync was overwritten");
            java.nio.file.Files.writeString(path, valid);
            config.reload();
            config.syncWithQuests(Set.of("NewNpc"), Set.of(), Set.of(), Set.of());
            config.reload();
            helper.assertTrue(config.getAllNpcNames().contains("NewNpc") && config.getNpcData("ReviewNpc").getDeliveryTime() == 275
                    && java.nio.file.Files.readString(backup).equals(valid), "Repair did not re-enable sync or preserve last valid file");
        } finally {
            java.nio.file.Files.write(path, original);
            if (previousBackup == null) java.nio.file.Files.deleteIfExists(backup);
            else java.nio.file.Files.write(backup, previousBackup);
            config.reload();
        }
        helper.succeed();
    }
}
