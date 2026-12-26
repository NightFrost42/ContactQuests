package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.data.DefaultReplies;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.llm.NpcLlmConfig;
import com.creeperyang.contactquests.llm.NpcLlmSavedData;
import com.creeperyang.contactquests.llm.NpcLlmService;
import com.creeperyang.contactquests.llm.NpcLlmUsage;
import com.creeperyang.contactquests.quest.QuestAudit;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.flechazo.contact.common.component.ContactDataComponents;
import com.flechazo.contact.common.item.PostcardItem;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.commands.CommandSource;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static com.creeperyang.contactquests.test.ContactQuestsLlmSettingsGameTests.listener;
import static com.creeperyang.contactquests.test.ContactQuestsLlmTransportGameTests.reaction;
import static com.creeperyang.contactquests.test.ContactQuestsReliabilityGameTests.online;
import static com.creeperyang.contactquests.test.ContactQuestsReliabilityGameTests.pending;

/** AI NPC 每天的上限：每人的回信数、全服的请求数、换日、重启、退信和用量统计。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsLlmLimitGameTests {
    private ContactQuestsLlmLimitGameTests() {}

    /** 换上独立的存档和配置，结束时全部还原。其他测试的 NPC 留在配置里，免得它们的回信被当成过期。 */
    private static final class World implements AutoCloseable {
        final ServerLevel level;
        final NpcLlmConfig.Config before = NpcLlmConfig.INSTANCE.current();
        final NpcLlmSavedData previous;
        final Clock clock = NpcLlmUsage.getClock();
        final Map<UUID, ServerPlayer> online;
        final List<ServerPlayer> joined = new ArrayList<>();
        NpcLlmSavedData store = new NpcLlmSavedData();

        World(GameTestHelper helper) throws Exception {
            level = helper.getLevel().getServer().overworld();
            previous = NpcLlmSavedData.Companion.get(level);
            online = online(level);
            level.getDataStorage().set("contactquests_npc_llm", store);
        }
        ContactQuestsLlmSettingsGameTests.Listener join() {
            var player = listener(level);
            online.put(player.getUUID(), player);
            joined.add(player);
            return player;
        }
        void configure(NpcLlmConfig.DailyLimit limit, NpcLlmConfig.Provider provider, Map<String, NpcLlmConfig.Npc> npcs) {
            var providers = new LinkedHashMap<>(before.getProviders());
            providers.putIfAbsent("mock", new NpcLlmConfig.Provider("mock", "", "", "fixed-mock", "low", 30, 1024, List.of("publish_quest")));
            providers.put("cqlimit", provider);
            var all = new LinkedHashMap<>(before.getNpcs());
            all.putAll(npcs);
            NpcLlmConfig.INSTANCE.configure(new NpcLlmConfig.Config(true, providers, all, 2, new NpcLlmConfig.Retry(),
                    new NpcLlmConfig.RewardLimits(), true, limit));
        }
        void restart() {
            store = ContactQuestsTestUtil.roundTrip(store, level.registryAccess());
            level.getDataStorage().set("contactquests_npc_llm", store);
        }
        void days(int days) { NpcLlmUsage.setClock(Clock.offset(clock, Duration.ofDays(days))); }
        NpcLlmSavedData.Conversation talk(ServerPlayer player, String npc) {
            return store.conversation(npc, team(player), player.getUUID(), "player");
        }
        /** 在主线程上等工作线程的结果，和服务器两刻之间处理任务时一样。 */
        void await(BooleanSupplier done, String what) {
            long end = System.nanoTime() + 5_000_000_000L;
            level.getServer().managedBlock(() -> done.getAsBoolean() || System.nanoTime() > end);
            if (!done.getAsBoolean()) throw new AssertionError("Timed out: " + what);
        }
        /** 寄一封信；会回信时等到回信写完。 */
        void send(ServerPlayer player, String npc, String text, ItemStack... items) {
            var stacks = new ArrayList<ItemStack>();
            stacks.add(PostcardItem.setText(PostcardItem.getPostcard(ResourceLocation.parse("contact:default"), false), text));
            stacks.addAll(List.of(items));
            NpcLlmService.INSTANCE.receive(player, npc, stacks);
            await(() -> talk(player, npc).getPendingId() == null, "reply of " + npc);
        }
        int letters(ServerPlayer player) { return store.getUsage().letters(player.getUUID(), name -> true); }
        /** 正在投递给这位玩家的明信片里，正文含 [part] 的张数。 */
        int cards(ServerPlayer player, String part) {
            int count = 0;
            for (Tag raw : RewardDeliverySavedData.Companion.get(level).save(new CompoundTag(), level.registryAccess()).getList("PendingRewards", Tag.TAG_COMPOUND)) {
                var entry = (CompoundTag) raw;
                if (!entry.getUUID("uuid").equals(player.getUUID())) continue;
                var mail = ItemStack.parseOptional(level.registryAccess(), entry.getCompound("parcel"));
                if (mail.getOrDefault(ContactDataComponents.POSTCARD_TEXT.get(), "").contains(part)) count += mail.getCount();
            }
            return count;
        }
        int returned(ServerPlayer player, Item item) { return pending(level, player.getUUID(), team(player), item); }

        @Override public void close() {
            store.all().forEach(talk -> talk.setPendingId(null));
            joined.forEach(player -> online.remove(player.getUUID()));
            NpcLlmUsage.setClock(clock);
            NpcLlmConfig.INSTANCE.configure(before);
            level.getDataStorage().set("contactquests_npc_llm", previous);
        }
    }

    private static UUID team(ServerPlayer player) {
        return FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow().getId();
    }

    private static NpcLlmConfig.Npc npc(String provider, NpcLlmConfig.DailyLimit limit) { return npc(provider, limit, List.of(), "", 0); }

    private static NpcLlmConfig.Npc npc(String provider, NpcLlmConfig.DailyLimit limit, List<String> tools, String chapter, int cooldown) {
        return new NpcLlmConfig.Npc(true, provider, "Persona", "player", 12, "", "", tools, chapter, "npc", 16, cooldown, false, null, null, null, limit);
    }

    private static final class Messages implements CommandSource {
        final List<String> lines = new ArrayList<>();
        @Override public void sendSystemMessage(Component message) { lines.add(message.getString()); }
        @Override public boolean acceptsSuccess() { return true; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    }

    private static String status(ServerLevel level, String player) throws Exception {
        var messages = new Messages();
        level.getServer().getCommands().getDispatcher().execute("contactquests admin status" + player,
                level.getServer().createCommandSourceStack().withSource(messages));
        return String.join("\n", messages.lines);
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 400)
    public static void aiLetterLimitReturnsMailUntilTheNextDay(GameTestHelper helper) throws Exception {
        try (var world = new World(helper)) {
            var player = world.join();
            var other = world.join();
            String a = "CQLimitA_" + player.getUUID(), b = "CQLimitB_" + player.getUUID(), own = "CQLimitOwn_" + player.getUUID();
            world.configure(new NpcLlmConfig.DailyLimit(2, 0), new NpcLlmConfig.Provider(),
                    Map.of(a, npc("mock", null), b, npc("mock", null), own, npc("mock", new NpcLlmConfig.DailyLimit(1, 0, "Own words of this NPC"))));
            String standard = DefaultReplies.INSTANCE.tooManyLetters("en_us");
            helper.assertTrue(DefaultReplies.INSTANCE.tooManyLetters("zh_cn").contains("明天") && !standard.contains("明天"), "The reply ignores the language");

            world.send(player, a, "first", new ItemStack(Items.DIAMOND));
            world.send(player, b, "second", new ItemStack(Items.DIAMOND));
            helper.assertTrue(world.letters(player) == 2 && world.returned(player, Items.DIAMOND) == 0 && world.store.getUsage().total().getRequests() == 2,
                    "Letters below the limit were not answered: " + world.letters(player));

            player.messages.clear();
            world.send(player, a, "third", new ItemStack(Items.EMERALD, 4));
            helper.assertTrue(world.returned(player, Items.EMERALD) == 4 && world.cards(player, "third") == 1 && world.cards(player, standard) == 1
                            && world.talk(player, a).getInbox().isEmpty() && player.messages.equals(List.of("contactquests.llm.daily_limit")),
                    "The letter above the limit was not returned once with an answer: " + player.messages);
            // 自动投递把退回的信再寄来：物品照样退回，不再多写一张。
            for (int i = 0; i < 3; i++) world.send(player, a, "fourth", new ItemStack(Items.EMERALD, 4));
            helper.assertTrue(world.returned(player, Items.EMERALD) == 16 && world.cards(player, "fourth") == 3 && world.cards(player, standard) == 1,
                    "Repeated letters lost items or multiplied: " + world.returned(player, Items.EMERALD) + ", " + world.cards(player, standard));
            helper.assertTrue(world.store.getUsage().total().getRequests() == 2 && world.letters(player) == 2, "A returned letter used the AI service");

            // 写了自己上限的 NPC 单独计数，不占用也不受制于合计。
            world.send(player, own, "own first", new ItemStack(Items.GOLD_INGOT));
            world.send(player, own, "own second", new ItemStack(Items.GOLD_INGOT, 5));
            helper.assertTrue(world.returned(player, Items.GOLD_INGOT) == 5 && world.cards(player, "Own words of this NPC") == 1
                    && world.store.getUsage().requests(own) == 1, "The own limit of an NPC was not used");
            world.send(other, a, "someone else", new ItemStack(Items.APPLE));
            helper.assertTrue(world.letters(other) == 1 && world.returned(other, Items.APPLE) == 0, "One player used up the letters of another");

            world.restart();
            world.send(player, b, "after the restart", new ItemStack(Items.COAL, 3));
            helper.assertTrue(world.returned(player, Items.COAL) == 3 && world.letters(player) == 3 && world.store.getUsage().total().getRequests() == 4,
                    "A restart reset the counters");

            world.days(1);
            world.send(player, a, "next day", new ItemStack(Items.IRON_INGOT));
            helper.assertTrue(world.letters(player) == 1 && world.returned(player, Items.IRON_INGOT) == 0 && world.store.getUsage().total().getRequests() == 1,
                    "The next day did not start from zero");
            world.restart();
            world.days(2);
            helper.assertTrue(world.store.getUsage().total().getRequests() == 0 && world.letters(player) == 0, "Counters of yesterday were loaded as today");
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 400)
    public static void aiQueuedLettersAboveTheLimitComeBack(GameTestHelper helper) throws Exception {
        try (var world = new World(helper)) {
            var player = world.join();
            String name = "CQQueue_" + player.getUUID();
            world.configure(new NpcLlmConfig.DailyLimit(2, 0), new NpcLlmConfig.Provider(), Map.of(name, npc("mock", null)));
            var talk = world.talk(player, name);
            for (int i = 1; i <= 4; i++) {
                talk.getInbox().add(new NpcLlmSavedData.Mail(UUID.randomUUID(), player.getUUID(), "queued " + i, List.of(new ItemStack(Items.EMERALD, i))));
            }
            // 物品已经用来交任务、没有剩余的信，超出上限时不必再寄什么。
            talk.getInbox().add(new NpcLlmSavedData.Mail(UUID.randomUUID(), player.getUUID(), "[Task submission]", List.of()));
            for (int i = 0; i < 12 && !talk.getInbox().isEmpty(); i++) {
                NpcLlmService.INSTANCE.tick(world.level);
                world.await(() -> talk.getPendingId() == null, "queued letter");
            }
            int kept = talk.getKeptItems().stream().mapToInt(ItemStack::getCount).sum();
            helper.assertTrue(talk.getInbox().isEmpty() && kept == 3 && world.returned(player, Items.EMERALD) == 7 && world.letters(player) == 2
                            && world.cards(player, DefaultReplies.INSTANCE.tooManyLetters("en_us")) == 1,
                    "Queued letters: kept " + kept + ", returned " + world.returned(player, Items.EMERALD) + ", left " + talk.getInbox().size());
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 400)
    public static void aiRequestLimitCountsRetriesAndTools(GameTestHelper helper) throws Exception {
        try (var world = new World(helper)) {
            var player = world.join();
            var level = world.level;
            String busy = "CQRequests_" + player.getUUID(), quests = "CQTools_" + player.getUUID(), single = "CQSingle_" + player.getUUID();
            var chapter = QuestGraphService.INSTANCE.createChapter(level, "cqtest:llm-daily-" + player.getUUID(), "Daily");
            var npcs = Map.of(busy, npc("mock", null), quests, npc("cqlimit", null, List.of("publish_quest"), chapter.getCodeString(), 0),
                    single, npc("mock", new NpcLlmConfig.DailyLimit(0, 1)));
            var tools = new NpcLlmConfig.Provider("mock", "", "", "fixed-mock", "low", 30, 1024, List.of("publish_quest"));
            world.configure(new NpcLlmConfig.DailyLimit(0, 3), tools, npcs);

            NpcLlmService.INSTANCE.receive(player, busy, List.of(PostcardItem.setText(
                    PostcardItem.getPostcard(ResourceLocation.parse("contact:default"), false), "CQ_MOCK_FAIL"), new ItemStack(Items.GOLD_INGOT, 5)));
            var talk = world.talk(player, busy);
            for (int tries = 1; tries <= 3; tries++) {
                int expected = tries;
                world.await(() -> talk.getFailures() == expected, "failure " + expected);
                helper.assertTrue(world.store.getUsage().total().getRequests() == expected, "Retry " + expected + " was not counted");
                talk.setRetryAfterTick(level.getGameTime());
                NpcLlmService.INSTANCE.tick(level);
            }
            helper.assertTrue(world.store.getUsage().total().getRequests() == 3 && talk.getFailures() == 3 && talk.getPendingId() != null
                            && talk.getInbox().size() == 1 && talk.getRetryAfterTick() > level.getGameTime() && world.returned(player, Items.GOLD_INGOT) == 0,
                    "A letter waiting for its answer was retried or lost above the limit");
            world.send(player, quests, "CQ_MOCK_PUBLISH", new ItemStack(Items.COAL, 2));
            helper.assertTrue(world.returned(player, Items.COAL) == 2 && world.store.getUsage().total().getRequests() == 3, "A new letter was sent above the limit");
            String text = status(level, "");
            helper.assertTrue(text.contains("AI requests today: 3, 0 left") && text.contains(busy) && text.contains("until midnight"), "Status: " + text);

            // 次日接着处理原来的信。
            world.days(1);
            talk.setRetryAfterTick(level.getGameTime());
            NpcLlmService.INSTANCE.tick(level);
            world.await(() -> talk.getFailures() == 4, "retry on the next day");
            helper.assertTrue(world.store.getUsage().total().getRequests() == 1, "The letter was not picked up the next day");
            talk.setPendingId(null);
            talk.getInbox().clear();

            // 委托发布用完额度时，保留工具结果。跨日读档后只写回信，不重复发布、退物或计费。
            world.days(2);
            world.configure(new NpcLlmConfig.DailyLimit(0, 1), tools, npcs);
            var publishing = world.talk(player, quests);
            NpcLlmService.INSTANCE.receive(player, quests, List.of(PostcardItem.setText(
                    PostcardItem.getPostcard(ResourceLocation.parse("contact:default"), false), "CQ_MOCK_PUBLISH"), new ItemStack(Items.COAL, 2)));
            world.await(() -> !publishing.getPendingTools().isEmpty() && publishing.getRetryAfterTick() > level.getGameTime(), "pending tool result");
            helper.assertTrue(world.store.getUsage().total().getRequests() == 1 && chapter.getQuests().size() == 1
                            && world.returned(player, Items.COAL) == 2 && publishing.getInbox().size() == 1, "Publishing exceeded the request limit or returned the pending letter");
            world.restart();
            var resumed = world.talk(player, quests);
            resumed.setRetryAfterTick(level.getGameTime());
            NpcLlmService.INSTANCE.tick(level);
            helper.assertTrue(world.store.getUsage().total().getRequests() == 1 && resumed.getPendingId() != null, "Restart bypassed quota");
            world.days(3);
            resumed.setRetryAfterTick(level.getGameTime());
            NpcLlmService.INSTANCE.tick(level);
            world.await(() -> resumed.getPendingId() == null, "finish saved publication");
            helper.assertTrue(world.store.getUsage().total().getRequests() == 1 && world.letters(player) == 1 && chapter.getQuests().size() == 1
                            && world.returned(player, Items.COAL) == 2, "Tool follow-up was repeated or lost");

            world.days(4);
            world.configure(new NpcLlmConfig.DailyLimit(0, 0), tools, npcs);
            world.send(player, single, "one", new ItemStack(Items.APPLE));
            world.send(player, single, "two", new ItemStack(Items.APPLE, 6));
            world.send(player, busy, "others go on", new ItemStack(Items.BREAD));
            helper.assertTrue(world.returned(player, Items.APPLE) == 6 && world.returned(player, Items.BREAD) == 0
                    && world.store.getUsage().requests(single) == 1 && world.store.getUsage().requests(busy) == 1, "The request limit of one NPC was not its own");
            text = status(level, "");
            helper.assertTrue(text.contains("AI requests today: 2, no limit") && text.contains("until midnight, letters are returned: " + single), "Status: " + text);
        }
        helper.succeed();
    }

    private static String toolCall(String name, String arguments) {
        var calls = new JsonArray();
        calls.add(ContactQuestsLlmTransportGameTests.tool("call_" + UUID.randomUUID(), name, arguments));
        return ContactQuestsLlmTransportGameTests.completion(JsonNull.INSTANCE, calls);
    }
    private static Set<String> offered(JsonObject body) {
        var names = new TreeSet<String>();
        if (body.has("tools")) body.getAsJsonArray("tools").forEach(tool -> names.add(tool.getAsJsonObject().getAsJsonObject("function").get("name").getAsString()));
        return names;
    }
    private static String lastMessage(JsonObject body) {
        var messages = body.getAsJsonArray("messages");
        return messages.get(messages.size() - 1).getAsJsonObject().get("content").getAsString();
    }

    /** 模型常常先查一次、或者第一次填错。它得有机会改正，否则玩家收到的信里写着有委托，任务书里却没有。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 400)
    public static void aiCorrectsARejectedQuestInTheSameLetter(GameTestHelper helper) throws Exception {
        try (var world = new World(helper); var endpoint = new ContactQuestsLlmTransportGameTests.Endpoint()) {
            var player = world.join();
            String name = "CQRounds_" + player.getUUID();
            var chapter = QuestGraphService.INSTANCE.createChapter(world.level, "cqtest:llm-rounds-" + player.getUUID(), "Rounds");
            var both = List.of("publish_quest", "get_quest");
            world.configure(new NpcLlmConfig.DailyLimit(0, 0), new NpcLlmConfig.Provider("openai_compatible", endpoint.url(), "", "model", "default", 5, 512, both),
                    Map.of(name, npc("cqlimit", null, both, chapter.getCodeString(), 0)));
            String good = "{\"key\":\"%s\",\"options\":{\"title\":\"%s\",\"x\":0,\"y\":0},\"tasks\":[{\"type\":\"contactquests:parcel_task\",\"data\":{\"item\":\"minecraft:apple\",\"count\":2}}],"
                    + "\"rewards\":[{\"type\":\"contactquests:parcel\",\"data\":{\"item\":\"minecraft:emerald\",\"count\":1}}]}";

            endpoint.answer(200, toolCall("publish_quest", good.formatted("apples", "Apples").replace("minecraft:apple", "minecraft:no_such_item")));
            endpoint.answer(200, toolCall("publish_quest", good.formatted("apples", "Apples")));
            endpoint.answer(200, reaction("Bring me two apples.", "keep"));
            world.send(player, name, "Any work for me?");
            var first = endpoint.request().body();
            var second = endpoint.request().body();
            var third = endpoint.request().body();
            var talk = world.talk(player, name);
            helper.assertTrue(offered(first).equals(Set.of("publish_quest")), "Without earlier quests there is nothing to look up: " + offered(first));
            helper.assertTrue(first.getAsJsonArray("tools").toString().contains("full item ID"), "The model is not told which fields a quest needs");
            helper.assertTrue(offered(second).equals(Set.of("publish_quest")) && lastMessage(second).startsWith("rejected:"),
                    "The model could not correct the rejected quest: " + offered(second) + ", " + lastMessage(second));
            helper.assertTrue(!third.has("tools") && third.has("response_format") && third.getAsJsonArray("messages").size() == 6
                    && lastMessage(third).equals(talk.getPublished().get("apples")), "The last request does not carry both rounds: " + third.getAsJsonArray("messages"));
            helper.assertTrue(world.store.getUsage().total().getRequests() == 3 && chapter.getQuests().size() == 1 && talk.getPendingTools().isEmpty()
                    && talk.getTurns().get(talk.getTurns().size() - 1).getText().equals("Bring me two apples."), "The corrected quest was not published once");

            // 第二封信：先查旧任务，再发新的；两个任务不能叠在同一个位置。
            endpoint.answer(200, toolCall("get_quest", "{\"key\":\"apples\"}"));
            endpoint.answer(200, toolCall("publish_quest", good.formatted("more", "More apples")));
            endpoint.answer(200, reaction("Two more, then.", "keep"));
            world.send(player, name, "Something else?");
            first = endpoint.request().body();
            second = endpoint.request().body();
            endpoint.request();
            helper.assertTrue(offered(first).equals(Set.of("get_quest", "publish_quest")) && lastMessage(first).contains("apples = Apples"),
                    "The model does not know its earlier quests: " + lastMessage(first));
            var read = JsonParser.parseString(lastMessage(second)).getAsJsonObject();
            helper.assertTrue(read.get("title").getAsString().equals("Apples") && !read.get("completed").getAsBoolean() && read.get("progress").getAsString().equals("0%"),
                    "The progress of a quest was not reported: " + read);
            var quests = chapter.getQuests();
            helper.assertTrue(quests.size() == 2 && (Math.abs(quests.get(0).getX() - quests.get(1).getX()) >= 1 || Math.abs(quests.get(0).getY() - quests.get(1).getY()) >= 1),
                    "Two quests of the NPC lie on top of each other");

            // 一直要求使用工具的模型也必须停下来写信。
            for (int i = 0; i < 3; i++) endpoint.answer(200, toolCall("get_quest", "{\"key\":\"unknown\"}"));
            endpoint.answer(200, reaction("Enough looking.", "keep"));
            int before = world.store.getUsage().total().getRequests();
            world.send(player, name, "And now?");
            for (int i = 0; i < 3; i++) helper.assertTrue(offered(endpoint.request().body()).size() == 2, "Round " + i + " had no tools");
            helper.assertTrue(!endpoint.request().body().has("tools") && world.store.getUsage().total().getRequests() == before + 4, "The number of rounds is not limited");
        }
        helper.succeed();
    }

    /** 改正到一半时重启：已经驳回的一轮不再执行，接着原来的进度。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 400)
    public static void aiToolRoundsContinueAfterARestart(GameTestHelper helper) throws Exception {
        try (var world = new World(helper); var endpoint = new ContactQuestsLlmTransportGameTests.Endpoint()) {
            var player = world.join();
            String name = "CQRoundsRestart_" + player.getUUID();
            var chapter = QuestGraphService.INSTANCE.createChapter(world.level, "cqtest:llm-rounds-restart-" + player.getUUID(), "Rounds");
            var tools = List.of("publish_quest");
            world.configure(new NpcLlmConfig.DailyLimit(0, 0), new NpcLlmConfig.Provider("openai_compatible", endpoint.url(), "", "model", "default", 5, 512, tools),
                    Map.of(name, npc("cqlimit", null, tools, chapter.getCodeString(), 0)));
            var talk = world.talk(player, name);
            var mail = new NpcLlmSavedData.Mail(UUID.randomUUID(), player.getUUID(), "Any work?", List.of());
            talk.getInbox().add(mail);
            talk.setPendingId(mail.getId());
            talk.setPendingPlayer(player.getUUID());
            talk.setPendingText(mail.getText());
            talk.getPendingTools().add(new NpcLlmSavedData.ToolState("one", "publish_quest", "{\"key\":\"x\"}", "rejected: tasks is required", 0));
            talk.getPendingTools().add(new NpcLlmSavedData.ToolState("two", "publish_quest", "{\"key\":\"y\"}", "rejected: rewards is required", 1));
            world.restart();
            endpoint.answer(200, reaction("Nothing today.", "keep"));
            NpcLlmService.INSTANCE.tick(world.level);
            world.await(() -> world.talk(player, name).getPendingId() == null, "the letter after the restart");
            var body = endpoint.request().body();
            helper.assertTrue(body.getAsJsonArray("messages").size() == 6 && offered(body).equals(Set.of("publish_quest")) && chapter.getQuests().isEmpty(),
                    "The rounds were not continued after the restart: " + body.getAsJsonArray("messages"));
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 400)
    public static void aiUsageCountsWhatTheServiceReports(GameTestHelper helper) throws Exception {
        try (var world = new World(helper); var endpoint = new ContactQuestsLlmTransportGameTests.Endpoint()) {
            var player = world.join();
            String name = "CQUsage_" + player.getUUID();
            var npcs = Map.of(name, npc("cqlimit", null));
            var limit = new NpcLlmConfig.DailyLimit(0, 100);
            var answer = JsonParser.parseString(reaction("Counted reply", "discard")).getAsJsonObject();

            world.configure(limit, new NpcLlmConfig.Provider("openai_compatible", endpoint.url(), "CQ_ABSENT_" + UUID.randomUUID().toString().replace("-", ""),
                    "model", "default", 5, 512, List.of()), npcs);
            NpcLlmService.INSTANCE.receive(player, name, List.of(new ItemStack(Items.DIAMOND)));
            var talk = world.talk(player, name);
            world.await(() -> talk.getFailures() == 1, "missing credential");
            helper.assertTrue(world.store.getUsage().total().getRequests() == 0 && world.store.getUsage().total().getUnreported() == 0,
                    "A request without a key never left the server but was counted");
            talk.setPendingId(null);
            talk.getInbox().clear();
            talk.setFailures(0);

            world.configure(limit, new NpcLlmConfig.Provider("openai_compatible", endpoint.url(), "", "model", "default", 5, 512, List.of()), npcs);
            endpoint.answer(200, answer.toString());
            world.send(player, name, "no usage");
            String text = status(world.level, "");
            helper.assertTrue(text.contains("AI requests today: 1, 99 left") && text.contains("Tokens used today: not reported"), "Status: " + text);

            answer.add("usage", JsonParser.parseString("{\"prompt_tokens\":1200,\"completion_tokens\":34,\"total_tokens\":1234}"));
            endpoint.answer(200, answer.toString());
            world.send(player, name, "with usage");
            // 内容不合格的回信同样已经计费。
            JsonObject unusable = JsonParser.parseString(reaction("No decision", null)).getAsJsonObject();
            unusable.add("usage", JsonParser.parseString("{\"prompt_tokens\":800,\"completion_tokens\":6}"));
            endpoint.answer(200, unusable.toString());
            NpcLlmService.INSTANCE.receive(player, name, List.of(new ItemStack(Items.DIAMOND)));
            world.await(() -> talk.getFailures() == 1, "unusable answer");
            world.restart();
            var total = world.store.getUsage().total();
            helper.assertTrue(total.getRequests() == 3 && total.getInput() == 2000 && total.getOutput() == 40 && total.getUnreported() == 1 && world.letters(player) == 2,
                    "Usage after a restart: " + total.getRequests() + ", " + total.getInput() + "/" + total.getOutput() + ", " + total.getUnreported());
            text = status(world.level, "");
            helper.assertTrue(text.contains("Tokens used today: 2000 in, 40 out (1 requests did not report theirs)"), "Status: " + text);
            ContactQuestsAdminGameTests.join(player);
            try {
                text = status(world.level, " \"" + player.getScoreboardName() + "\"");
            } finally {
                ContactQuestsAdminGameTests.leave(player);
            }
            helper.assertTrue(text.contains("Letters answered by AI today: 2") && !text.contains("Tokens"), "Status of a player: " + text);

            // 2.3.0 的存档没有这些记录。
            var old = ContactQuestsTestUtil.roundTrip(world.store, world.level.registryAccess(), tag -> tag.remove("Usage"));
            helper.assertTrue(old.getUsage().total().getRequests() == 0 && old.all().size() == world.store.all().size(), "An older save could not be read");
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void aiLimitSettingsInheritAndNameMistakes(GameTestHelper helper) throws Exception {
        var path = FMLPaths.CONFIGDIR.get().resolve("contactquests/npc_llm.json");
        var backup = path.resolveSibling("npc_llm.json.bak");
        byte[] original = Files.exists(path) ? Files.readAllBytes(path) : null, originalBackup = Files.exists(backup) ? Files.readAllBytes(backup) : null;
        var active = NpcLlmConfig.INSTANCE.current();
        String start = "{\"enabled\": true, \"providers\": {\"mock\": {}}, ";
        String npcs = "\"npcs\": {\"CQPlain\": {\"enabled\": true}, \"CQOwn\": {\"enabled\": true, \"dailyLimit\": {\"maxRequests\": 50}}}";
        try {
            Files.writeString(path, start + npcs + "}");
            NpcLlmConfig.INSTANCE.reload();
            var written = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            helper.assertTrue(NpcLlmConfig.INSTANCE.getProblem() == null && written.getAsJsonObject("dailyLimit").get("maxLettersPerPlayer").getAsInt() == 100
                            && written.getAsJsonObject("dailyLimit").get("maxRequests").getAsInt() == 1000
                            && written.getAsJsonObject("npcs").getAsJsonObject("CQOwn").getAsJsonObject("dailyLimit").size() == 1,
                    "An older file was rejected or did not gain the new setting: " + NpcLlmConfig.INSTANCE.getProblem());

            Files.writeString(path, start + npcs + ", \"dailyLimit\": {\"maxLettersPerPlayer\": 7, \"maxRequests\": 30, \"reply\": \"Too much\"}}");
            NpcLlmConfig.INSTANCE.reload();
            var config = NpcLlmConfig.INSTANCE.current();
            var plain = NpcLlmConfig.INSTANCE.dailyLimit(config.getNpcs().get("CQPlain"));
            var own = NpcLlmConfig.INSTANCE.dailyLimit(config.getNpcs().get("CQOwn"));
            helper.assertTrue(plain.equals(new NpcLlmConfig.DailyLimit(7, 30, "Too much")) && own.equals(new NpcLlmConfig.DailyLimit(7, 50, "Too much")),
                    "An NPC did not inherit the settings it leaves out: " + plain + ", " + own);
            var findings = QuestAudit.Companion.run(ServerQuestFile.INSTANCE).stream().filter(finding -> finding.getKey().equals("ai_limit"))
                    .map(finding -> finding.getMessage().getString()).toList();
            helper.assertTrue(findings.size() == 1 && findings.get(0).contains("CQOwn") && findings.get(0).contains("50") && findings.get(0).contains("30"),
                    "An unreachable limit was not reported: " + findings);

            for (var bad : Map.of("\"dailyLimit\": {\"maxRequests\": -1}", "dailyLimit.maxRequests", "\"dailyLimit\": {\"maxLettersPerPlayer\": 1000001}",
                    "dailyLimit.maxLettersPerPlayer", "\"dailyLimit\": {\"reply\": \"" + "x".repeat(2001) + "\"}", "dailyLimit.reply").entrySet()) {
                Files.writeString(path, start + npcs + ", " + bad.getKey() + "}");
                NpcLlmConfig.INSTANCE.reload();
                String problem = String.valueOf(NpcLlmConfig.INSTANCE.getProblem());
                helper.assertTrue(problem.contains(bad.getValue()) && NpcLlmConfig.INSTANCE.current() == config, bad.getValue() + ": " + problem);
            }
            Files.writeString(path, start + "\"npcs\": {\"CQOwn\": {\"dailyLimit\": {\"maxRequests\": -1}}}}");
            NpcLlmConfig.INSTANCE.reload();
            helper.assertTrue(String.valueOf(NpcLlmConfig.INSTANCE.getProblem()).contains("npcs.CQOwn.dailyLimit.maxRequests"), "The NPC with the mistake was not named");
        } finally {
            if (original == null) Files.deleteIfExists(path); else Files.write(path, original);
            if (originalBackup == null) Files.deleteIfExists(backup); else Files.write(backup, originalBackup);
            NpcLlmConfig.INSTANCE.reload();
            NpcLlmConfig.INSTANCE.configure(active);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 400)
    public static void aiRejectedToolRetriesStayWithinQuota(GameTestHelper helper) throws Exception {
        try (var world = new World(helper); var endpoint = new ContactQuestsLlmTransportGameTests.Endpoint()) {
            var player = world.join();
            String name = "CQRetry_" + player.getUUID();
            var chapter = QuestGraphService.INSTANCE.createChapter(world.level, "cqtest:llm-retry-" + player.getUUID(), "Retry");
            var tools = List.of("publish_quest");
            world.configure(new NpcLlmConfig.DailyLimit(0, 1), new NpcLlmConfig.Provider("openai_compatible", endpoint.url(), "", "model", "default", 5, 512, tools),
                    Map.of(name, npc("cqlimit", null, tools, chapter.getCodeString(), 0)));
            endpoint.answer(200, toolCall("publish_quest", "{}"));
            endpoint.answer(503, "temporarily unavailable");
            var talk = world.talk(player, name);
            NpcLlmService.INSTANCE.submit(player, name, "Any work?");
            world.await(() -> !talk.getPendingTools().isEmpty() && talk.getRetryAfterTick() > world.level.getGameTime(), "rejected tool result");
            for (int day = 0; day < 2; day++) {
                world.days(day);
                for (int retry = 0; retry < 4; retry++) {
                    talk.setRetryAfterTick(world.level.getGameTime());
                    NpcLlmService.INSTANCE.tick(world.level);
                    if (day == 1 && retry == 0) world.await(() -> talk.getFailures() == 1, "follow-up failed");
                }
                helper.assertTrue(world.store.getUsage().total().getRequests() == 1 && talk.getFailures() == day
                                && talk.getInbox().size() == 1 && chapter.getQuests().isEmpty(), "Tool retries exceeded quota on day " + day);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 400)
    public static void aiTeamContinuesAfterSenderLeaves(GameTestHelper helper) throws Exception {
        try (var world = new World(helper); var endpoint = new ContactQuestsLlmTransportGameTests.Endpoint()) {
            var leader = world.join();
            var sender = world.join();
            world.online.remove(leader.getUUID());
            world.online.remove(sender.getUUID());
            var group = ContactQuestsBoundaryTests.party(leader);
            ContactQuestsBoundaryTests.join(group, leader, sender);
            world.online.put(leader.getUUID(), leader);
            world.online.put(sender.getUUID(), sender);
            String name = "CQTeam_" + sender.getUUID();
            var chapter = QuestGraphService.INSTANCE.createChapter(world.level, "cqtest:llm-left-" + sender.getUUID(), "Team");
            var tools = List.of("publish_quest");
            world.configure(new NpcLlmConfig.DailyLimit(0, 0), new NpcLlmConfig.Provider("openai_compatible", endpoint.url(), "", "model", "default", 5, 512, tools),
                    Map.of(name, new NpcLlmConfig.Npc(true, "cqlimit", "Persona", "team", 12, "", "", tools, chapter.getCodeString(), "npc", 16, 0)));
            var talk = world.store.conversation(name, group.getId(), sender.getUUID(), "team");
            endpoint.answer(200, toolCall("publish_quest", "{}"));
            endpoint.answer(503, "temporarily unavailable");
            endpoint.answer(200, reaction("OK", "return"));
            NpcLlmService.INSTANCE.receive(sender, name, List.of(new ItemStack(Items.GOLD_INGOT, 2)));
            world.await(() -> talk.getFailures() == 1, "failed tool follow-up");
            world.online.remove(leader.getUUID());
            world.online.remove(sender.getUUID());
            group.leave(sender.getUUID());
            world.online.put(leader.getUUID(), leader);
            world.online.put(sender.getUUID(), sender);
            world.restart();
            var resumed = world.store.conversation(name, group.getId(), leader.getUUID(), "team");
            NpcLlmService.INSTANCE.submit(leader, name, "Next letter");
            NpcLlmService.INSTANCE.tick(world.level);
            world.await(() -> resumed.getInbox().isEmpty(), "next team letter");
            helper.assertTrue(world.letters(leader) == 1 && world.store.getUsage().total().getRequests() == 3
                            && resumed.getPendingTools().isEmpty() && world.returned(sender, Items.GOLD_INGOT) == 2
                            && chapter.getQuests().isEmpty(), "A departed sender blocked the team, lost mail or replayed a tool");
        }
        helper.succeed();
    }
}
