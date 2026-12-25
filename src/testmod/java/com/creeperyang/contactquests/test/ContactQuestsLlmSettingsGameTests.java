package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.llm.NpcLlmConfig;
import com.creeperyang.contactquests.llm.NpcLlmSavedData;
import com.creeperyang.contactquests.llm.NpcLlmService;
import com.creeperyang.contactquests.llm.NpcLlmTools;
import com.creeperyang.contactquests.llm.NpcLlmTransport;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.creeperyang.contactquests.quest.QuestGraphSync;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.*;

import static com.creeperyang.contactquests.test.ContactQuestsReliabilityGameTests.online;
import static com.creeperyang.contactquests.test.ContactQuestsReliabilityGameTests.pending;

/** AI NPC 的可配置项：旧配置补写、重试与放弃、离线暂停、奖励限制、停用后取回。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsLlmSettingsGameTests {
    private ContactQuestsLlmSettingsGameTests() {}

    static final class Listener extends FakePlayer {
        final List<String> messages = new ArrayList<>();
        final List<String> texts = new ArrayList<>();
        Listener(ServerLevel level) { super(level, new GameProfile(UUID.randomUUID(), "CQ" + UUID.randomUUID().toString().substring(0, 8))); }
        @Override public void sendSystemMessage(Component message) {
            texts.add(message.getString());
            if (message.getContents() instanceof TranslatableContents contents) messages.add(contents.getKey());
        }
    }

    static Listener listener(ServerLevel level) {
        var player = new Listener(level);
        ((TeamManagerImpl) FTBTeamsAPI.api().getManager()).playerLoggedIn(null, player.getUUID(), player.getGameProfile().getName());
        return player;
    }

    private static UUID team(ServerPlayer player) {
        return FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow().getId();
    }

    private static NpcLlmConfig.Npc npc(NpcLlmConfig.Retry retry) {
        return new NpcLlmConfig.Npc(true, "mock", "Persona", "player", 12, "", "", List.of(), "", "npc", 16, 0, false, retry);
    }

    private static NpcLlmSavedData.Mail letter(ServerPlayer player, NpcLlmSavedData.Conversation c, ItemStack... items) {
        var mail = new NpcLlmSavedData.Mail(UUID.randomUUID(), player.getUUID(), "settings letter", List.of(items));
        c.getInbox().add(mail);
        return mail;
    }

    private static void begin(NpcLlmSavedData.Conversation c, NpcLlmSavedData.Mail mail) {
        c.setPendingId(mail.getId());
        c.setPendingPlayer(mail.getPlayerId());
        c.setPendingText(mail.getText());
    }

    private static void fail(ServerLevel level, NpcLlmSavedData.Conversation c, NpcLlmConfig.Npc npc) throws Exception {
        var method = Arrays.stream(NpcLlmService.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("fail") && m.getParameterCount() == 6).findFirst().orElseThrow();
        method.setAccessible(true);
        method.invoke(NpcLlmService.INSTANCE, level, c, npc, c.getKey(), c.getPendingId(), new IllegalStateException("expected test failure"));
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void llmOldConfigGainsNewSettingsWithoutLosingContent(GameTestHelper helper) throws Exception {
        var path = FMLPaths.CONFIGDIR.get().resolve("contactquests/npc_llm.json");
        var backup = path.resolveSibling("npc_llm.json.bak");
        var original = Files.exists(path) ? Files.readAllBytes(path) : null;
        var originalBackup = Files.exists(backup) ? Files.readAllBytes(backup) : null;
        var active = NpcLlmConfig.INSTANCE.current();
        String old = """
                {
                  "enabled": true,
                  "my_note": "keep <me> & 'this'",
                  "providers": {"local": {"transport": "openai_compatible", "endpoint": "http://[::1]:11434/v1", "model": "m",
                    "reasoning": "default", "timeoutSeconds": 45, "maxTokens": 900, "tools": null, "proxy_hint": 7}},
                  "npcs": {
                    "Alice": {"enabled": true, "provider": "local", "persona": "A"},
                    "Bob": {"enabled": true, "provider": "local", "persona": "B", "retry": {"maxRetries": 1}}
                  },
                  "retry": {"delayTicks": 60, "maxDelayTicks": 600}
                }
                """;
        try {
            Files.writeString(path, old);
            NpcLlmConfig.INSTANCE.reload();
            var config = NpcLlmConfig.INSTANCE.current();
            var provider = config.getProviders().get("local");
            helper.assertTrue(provider != null && provider.getTimeoutSeconds() == 45 && provider.getUserAgent().equals("Magpie/0.1.3933")
                    && provider.getMaxTokensField().equals("max_tokens") && provider.getTools().isEmpty(),
                    "The old configuration, IPv6 loopback endpoint or null field was rejected");
            var alice = NpcLlmConfig.INSTANCE.retry(config.getNpcs().get("Alice"));
            var bob = NpcLlmConfig.INSTANCE.retry(config.getNpcs().get("Bob"));
            helper.assertTrue(alice.getMaxRetries() == 5 && alice.getDelayTicks() == 60 && alice.getOnFailure().equals("wait")
                    && bob.getMaxRetries() == 1 && bob.getDelayTicks() == 60 && bob.getMaxDelayTicks() == 600,
                    "A partial NPC override did not inherit the remaining global settings");

            JsonObject written = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            var writtenProvider = written.getAsJsonObject("providers").getAsJsonObject("local");
            helper.assertTrue(written.get("workerThreads").getAsInt() == 2 && written.get("allowCheckmarkTasks").getAsBoolean()
                    && written.getAsJsonObject("rewardLimits").get("maxRewards").getAsInt() == 4
                    && written.getAsJsonObject("retry").get("maxRetries").getAsInt() == 5
                    && written.getAsJsonObject("retry").get("delayTicks").getAsInt() == 60
                    && writtenProvider.get("userAgent").getAsString().equals("Magpie/0.1.3933"),
                    "New settings were not written into the old file");
            helper.assertTrue(written.get("my_note").getAsString().equals("keep <me> & 'this'") && writtenProvider.get("proxy_hint").getAsInt() == 7
                    && writtenProvider.get("tools").isJsonNull() && !Files.readString(path).contains("\\u003c")
                    && written.getAsJsonObject("npcs").getAsJsonObject("Bob").getAsJsonObject("retry").size() == 1,
                    "Completing the file changed or removed existing content");
            helper.assertTrue(Files.readString(backup).equals(old), "The previous file was not kept as a backup");

            byte[] settled = Files.readAllBytes(path);
            Files.delete(backup);
            NpcLlmConfig.INSTANCE.reload();
            helper.assertTrue(Arrays.equals(settled, Files.readAllBytes(path)) && Files.notExists(backup), "An up-to-date file was rewritten");

            Files.writeString(path, old.replace("\"timeoutSeconds\": 45", "\"timeoutSeconds\": 999"));
            NpcLlmConfig.INSTANCE.reload();
            helper.assertTrue(NpcLlmConfig.INSTANCE.current().getProviders().get("local").getTimeoutSeconds() == 45
                    && Files.readString(path).contains("999") && !Files.readString(path).contains("workerThreads"),
                    "A rejected file replaced the active configuration or was modified");
        } finally {
            if (original == null) Files.deleteIfExists(path); else Files.write(path, original);
            if (originalBackup == null) Files.deleteIfExists(backup); else Files.write(backup, originalBackup);
            // 重新读取，否则“配置没有生效”的记录会留给其他测试。
            NpcLlmConfig.INSTANCE.reload();
            NpcLlmConfig.INSTANCE.configure(active);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void llmInvalidSettingsNameTheExactField(GameTestHelper helper) {
        var active = NpcLlmConfig.INSTANCE.current();
        var good = new NpcLlmConfig.Provider();
        var expectations = new LinkedHashMap<NpcLlmConfig.Config, String>();
        expectations.put(new NpcLlmConfig.Config(true, Map.of("mock", good), Map.of("Alice", npc(new NpcLlmConfig.Retry(5, 200, 100)))), "npcs.Alice.retry.maxDelayTicks");
        expectations.put(new NpcLlmConfig.Config(true, Map.of("mock", good), Map.of("Alice", npc(new NpcLlmConfig.Retry(5, 200, 1200, "drop")))), "npcs.Alice.retry.onFailure");
        expectations.put(new NpcLlmConfig.Config(true, Map.of("mock", good), Map.of(), 0), "workerThreads");
        expectations.put(new NpcLlmConfig.Config(true, Map.of("mock", good), Map.of(), 2, new NpcLlmConfig.Retry(),
                new NpcLlmConfig.RewardLimits(4, 64, 128, false, List.of("Not An Item"))), "rewardLimits.allowedItems");
        expectations.put(new NpcLlmConfig.Config(true, Map.of("bad", new NpcLlmConfig.Provider("mock", "", "", "m", "default", 30, 1024,
                List.of(), "换行", "max_tokens")), Map.of()), "providers.bad.userAgent");
        expectations.put(new NpcLlmConfig.Config(true, Map.of("bad", new NpcLlmConfig.Provider("mock", "", "", "m", "default", 30, 1024,
                List.of(), "", "tokens")), Map.of()), "providers.bad.maxTokensField");
        expectations.forEach((config, field) -> {
            String reason = "";
            try { NpcLlmConfig.INSTANCE.configure(config); } catch (IllegalArgumentException expected) { reason = expected.getMessage(); }
            helper.assertTrue(reason.contains(field) && NpcLlmConfig.INSTANCE.current() == active, "Expected an error naming " + field + ", got: " + reason);
        });
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void llmRetryBacksOffThenWaitsOrReturnsMail(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var player = listener(level);
        var online = online(level);
        var store = new NpcLlmSavedData();
        online.put(player.getUUID(), player);
        try {
            String name = "CQRetry_" + player.getUUID();
            var waiting = npc(new NpcLlmConfig.Retry(3, 100, 300, "wait"));
            var c = store.conversation(name, team(player), player.getUUID(), "player");
            var mail = letter(player, c, new ItemStack(Items.DIAMOND, 4));
            begin(c, mail);
            long now = level.getGameTime();
            var delays = new ArrayList<Long>();
            for (int i = 0; i < 6; i++) {
                fail(level, c, waiting);
                delays.add(c.getRetryAfterTick() - now);
            }
            helper.assertTrue(delays.equals(List.of(100L, 200L, 300L, 300L, 300L, 300L)), "Unexpected retry delays: " + delays);
            helper.assertTrue(player.messages.equals(List.of("contactquests.llm.connection_failed", "contactquests.llm.retry_exhausted")),
                    "The player was notified more or less than twice: " + player.messages);
            helper.assertTrue(c.getInbox().contains(mail) && mail.getId().equals(c.getPendingId()), "Exhausted retries dropped the letter");
            store = ContactQuestsTestUtil.roundTrip(store, level.registryAccess());
            c = store.all().getFirst();
            helper.assertTrue(c.getFailures() == 6, "Failure count restarted after a reload");

            player.messages.clear();
            var returning = npc(new NpcLlmConfig.Retry(1, 100, 300, "return"));
            c = store.conversation(name + "_return", team(player), player.getUUID(), "player");
            c.getKeptItems().add(new ItemStack(Items.EMERALD, 9));
            begin(c, letter(player, c, new ItemStack(Items.GOLD_INGOT, 5)));
            fail(level, c, returning);
            helper.assertTrue(c.getPendingId() != null && pending(level, player.getUUID(), team(player), Items.GOLD_INGOT) == 0,
                    "The letter was returned before its retries were used up");
            fail(level, c, returning);
            helper.assertTrue(c.getPendingId() == null && c.getInbox().isEmpty() && c.getFailures() == 0 && c.getKeptItems().size() == 1
                    && pending(level, player.getUUID(), team(player), Items.GOLD_INGOT) == 5
                    && pending(level, player.getUUID(), team(player), Items.EMERALD) == 0,
                    "Giving up did not return exactly this letter's attachments");
            helper.assertTrue(player.messages.contains("contactquests.llm.returned"), "The player was not told about the returned letter");
        } finally {
            online.remove(player.getUUID());
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void llmOfflineSendersPauseWithoutBlockingTeammates(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        ServerPlayer absent = listener(level), present = listener(level);
        var online = online(level);
        var active = NpcLlmConfig.INSTANCE.current();
        var previousStore = NpcLlmSavedData.Companion.get(level);
        var store = new NpcLlmSavedData();
        String name = "CQOffline_" + absent.getUUID();
        var npc = new NpcLlmConfig.Npc(true, "mock", "Persona", "team", 12, "", "", List.of(), "", "npc", 16, 0);
        var c = store.conversation(name, team(present), present.getUUID(), "team");
        var first = letter(absent, c);
        try {
            NpcLlmConfig.INSTANCE.configure(new NpcLlmConfig.Config(true, Map.of("mock", new NpcLlmConfig.Provider()), Map.of(name, npc)));
            level.getDataStorage().set("contactquests_npc_llm", store);
            NpcLlmService.INSTANCE.tick(level);
            helper.assertTrue(c.getPendingId() == null && c.getInbox().size() == 1, "A request was started for an offline player");

            // 请求失败等待重试期间寄信人下线：队友的信先处理，原信保留在队列里。
            begin(c, first);
            c.setFailures(2);
            var second = letter(present, c);
            online.put(present.getUUID(), present);
            NpcLlmService.INSTANCE.tick(level);
            // 模拟服务商可能在同一 tick 内就答复，此时队友的信已经处理完。
            helper.assertTrue((second.getId().equals(c.getPendingId()) || c.getPendingId() == null && !c.getInbox().contains(second))
                            && c.getFailures() == 0 && c.getInbox().contains(first),
                    "An offline teammate blocked or lost queued mail");
        } finally {
            // 让已提交的模拟请求在返回时识别为过期。
            c.setPendingId(null);
            c.getInbox().clear();
            online.remove(present.getUUID());
            NpcLlmConfig.INSTANCE.configure(active);
            level.getDataStorage().set("contactquests_npc_llm", previousStore);
        }
        helper.succeed();
    }

    private static String publish(GameTestHelper helper, ServerPlayer player, NpcLlmSavedData.Conversation c, NpcLlmConfig.Npc npc,
                                  String key, String task, String rewards) {
        var provider = new NpcLlmConfig.Provider("mock", "", "", "fixed-mock", "low", 30, 1024, List.of("publish_quest"));
        var args = JsonParser.parseString("{\"key\":\"" + key + "\",\"tasks\":[{\"type\":\"" + task + "\"}],\"rewards\":[" + rewards + "]}").getAsJsonObject();
        return NpcLlmTools.INSTANCE.execute(helper.getLevel(), player, c, npc, provider, new NpcLlmTransport.Tool(key, "publish_quest", args));
    }

    private static String item(String id, int count, int bonus) {
        return "{\"type\":\"contactquests:parcel\",\"data\":{\"item\":\"" + id + "\",\"count\":" + count + ",\"random_bonus\":" + bonus + "}}";
    }

    private static String table(String type, String... entries) {
        return "{\"type\":\"contactquests:" + type + "\",\"data\":{\"table_data\":{\"rewards\":[" + String.join(",", entries) + "]}}}";
    }

    private static String entry(String id, int count) {
        return "{\"type\":\"ftbquests:item\",\"item\":\"" + id + "\",\"count\":" + count + "}";
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void llmPublishedRewardsStayWithinConfiguredLimits(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = listener(level);
        var chapter = QuestGraphService.INSTANCE.createChapter(level, "cqtest:llm-limits-" + player.getUUID(), "Limits");
        var limits = new NpcLlmConfig.RewardLimits(2, 10, 15, false, List.of(), List.of("minecraft:netherite_ingot", "#minecraft:beds"));
        var npc = new NpcLlmConfig.Npc(true, "mock", "Persona", "player", 12, "", "", List.of("publish_quest"), chapter.getCodeString(),
                "limits", 2, 0, false, null, limits, false);
        var c = new NpcLlmSavedData().conversation("CQLimits", team(player), player.getUUID(), "player");
        String contact = "contactquests:postcard_task";

        var rejected = new LinkedHashMap<String, String>();
        rejected.put(item("minecraft:apple", 11, 0), "At most 10");
        rejected.put(item("minecraft:apple", 8, 5), "At most 10");
        rejected.put(item("minecraft:apple", 8, 0) + "," + item("minecraft:bread", 8, 0), "15 items in total");
        rejected.put(item("minecraft:apple", 1, 0) + "," + item("minecraft:bread", 1, 0) + "," + item("minecraft:carrot", 1, 0), "at most 2 rewards");
        rejected.put(table("parcel_all_table", entry("minecraft:apple", 8), entry("minecraft:bread", 8)), "15 items in total");
        rejected.put(table("parcel_all_table", entry("minecraft:apple", 1), entry("minecraft:bread", 1), entry("minecraft:carrot", 1)), "at most 2 rewards");
        rejected.put(table("parcel_choice", entry("minecraft:apple", 1), entry("minecraft:bread", 11)), "At most 10");
        rejected.put(item("minecraft:netherite_ingot", 1, 0), "not allowed");
        rejected.put(table("parcel_random", entry("minecraft:red_bed", 1)), "not allowed");
        rejected.put("{\"type\":\"contactquests:parcel\",\"data\":{\"item\":{\"id\":\"minecraft:apple\",\"count\":1,"
                + "\"components\":{\"minecraft:custom_name\":\"\\\"Forged\\\"\"}}}}", "custom item data");
        int index = 0;
        for (var bad : rejected.entrySet()) {
            String reason = "";
            try { publish(helper, player, c, npc, "bad" + index++, contact, bad.getKey()); }
            catch (IllegalArgumentException expected) { reason = String.valueOf(expected.getMessage()); }
            helper.assertTrue(reason.contains(bad.getValue()), "Reward " + bad.getKey() + " was not rejected as '" + bad.getValue() + "': " + reason);
        }
        String reason = "";
        try { publish(helper, player, c, npc, "checkmark", "ftbquests:checkmark", item("minecraft:apple", 1, 0)); }
        catch (IllegalArgumentException expected) { reason = expected.getMessage(); }
        helper.assertTrue(reason.contains("Unauthorized tasks type"), "Disabled checkmark task was published: " + reason);
        helper.assertTrue(chapter.getQuests().isEmpty() && c.getPublished().isEmpty(), "A rejected publication changed the quest graph");

        // 自选与随机只给其中一项，按最多的一项计算，而不是全部相加。
        String choice = publish(helper, player, c, npc, "choice", contact,
                table("parcel_choice", entry("minecraft:apple", 10), entry("minecraft:bread", 10)));
        publish(helper, player, c, npc, "plain", contact, item("minecraft:apple", 5, 5) + "," + item("minecraft:bread", 5, 0));
        boolean full = false;
        try { publish(helper, player, c, npc, "third", contact, item("minecraft:apple", 1, 0)); }
        catch (IllegalArgumentException expected) { full = expected.getMessage().contains("quota"); }
        helper.assertTrue(full && chapter.getQuests().size() == 2, "Publication quota was not enforced");
        QuestGraphService.INSTANCE.deleteQuest(level, choice);
        publish(helper, player, c, npc, "third", contact, item("minecraft:apple", 1, 0));
        helper.assertTrue(chapter.getQuests().size() == 2 && c.getPublished().keySet().equals(Set.of("plain", "third")),
                "A deleted quest still used up a publication slot");
        // 发布的任务在本 tick 结束时写盘；找不到时 chapterFile 会抛出异常。
        QuestGraphSync.flush();
        for (var quest : chapter.getQuests()) ContactQuestsGraphSyncGameTests.chapterFile(quest);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void llmRetiredNpcReturnsEverythingItHolds(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var player = listener(level);
        var other = listener(level);
        var active = NpcLlmConfig.INSTANCE.current();
        var previousStore = NpcLlmSavedData.Companion.get(level);
        var store = new NpcLlmSavedData();
        String name = "CQRetired_" + player.getUUID();
        var c = store.conversation(name, team(player), player.getUUID(), "player");
        c.getKeptItems().add(new ItemStack(Items.EMERALD, 2));
        c.getRewardItems().add(new NpcLlmSavedData.RewardEscrow(player.getUUID(), new ArrayList<>(List.of(new ItemStack(Items.APPLE, 3)))));
        begin(c, letter(player, c, new ItemStack(Items.DIAMOND, 4)));
        var foreign = store.conversation(name, team(other), other.getUUID(), "player");
        foreign.getKeptItems().add(new ItemStack(Items.EMERALD, 7));
        try {
            level.getDataStorage().set("contactquests_npc_llm", store);
            NpcLlmConfig.INSTANCE.configure(new NpcLlmConfig.Config(true, Map.of("mock", new NpcLlmConfig.Provider()), Map.of()));
            helper.assertTrue(NpcLlmService.INSTANCE.namesHoldingItems(level).equals(Set.of(name)), "A removed NPC is missing from command suggestions");
            helper.assertTrue(NpcLlmService.INSTANCE.releaseKept(player, name) && !NpcLlmService.INSTANCE.releaseKept(player, name),
                    "Items held by a removed NPC could not be recovered exactly once");
            UUID home = team(player);
            helper.assertTrue(pending(level, player.getUUID(), home, Items.EMERALD) == 2 && pending(level, player.getUUID(), home, Items.APPLE) == 3
                    && pending(level, player.getUUID(), home, Items.DIAMOND) == 4 && c.getPendingId() == null && c.getInbox().isEmpty()
                    && foreign.getKeptItems().size() == 1, "Recovery lost an item or crossed into another player's conversation");
        } finally {
            NpcLlmConfig.INSTANCE.configure(active);
            level.getDataStorage().set("contactquests_npc_llm", previousStore);
        }
        helper.succeed();
    }
}
