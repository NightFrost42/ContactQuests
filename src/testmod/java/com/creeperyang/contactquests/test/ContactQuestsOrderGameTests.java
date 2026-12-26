package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import com.creeperyang.contactquests.compat.kubejs.KubeJSNpcSavedData;
import com.creeperyang.contactquests.config.StarterFiles;
import com.creeperyang.contactquests.data.DataManager;
import com.creeperyang.contactquests.data.TaskDeliverySavedData;
import com.creeperyang.contactquests.machine.MachineState;
import com.creeperyang.contactquests.order.OrderBoard;
import com.creeperyang.contactquests.order.OrderFile;
import com.creeperyang.contactquests.order.OrderMarks;
import com.creeperyang.contactquests.order.OrderPeriod;
import com.creeperyang.contactquests.order.OrderProblems;
import com.creeperyang.contactquests.order.OrderReceipts;
import com.creeperyang.contactquests.order.OrderSavedData;
import com.creeperyang.contactquests.order.OrderTime;
import com.creeperyang.contactquests.quest.QuestAudit;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.creeperyang.contactquests.quest.reward.ParcelReward;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.flechazo.contact.common.item.ParcelItem;
import com.flechazo.contact.common.registry.ItemRegistry;
import com.flechazo.contact.platform.PlatformHelper;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import dev.ftb.mods.ftbquests.quest.reward.RewardAutoClaim;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.items;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.party;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.player;
import static com.creeperyang.contactquests.test.ContactQuestsQuestBatchGameTests.run;

/** 轮换订单：按文件出订单、到时间更换、重启和长时间关服、截止前后的寄件，以及写错的文件。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsOrderGameTests {
    private ContactQuestsOrderGameTests() {}

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 一套互不干扰的订单：自己的文件夹、自己的记录、可以拨动的时间。 */
    private static final class Fixture implements AutoCloseable {
        final ServerLevel level;
        final String id;
        final Path folder;
        OrderSavedData saved = new OrderSavedData();
        OrderBoard board;
        long day = 24_000L * 100 + 500;
        long millis = LocalDateTime.of(2030, 1, 2, 15, 30).atZone(ZONE).toInstant().toEpochMilli();

        Fixture(GameTestHelper helper, String id) throws IOException {
            level = helper.getLevel().getServer().overworld();
            this.id = id;
            folder = FMLPaths.GAMEDIR.get().resolve("contactquests-order-tests").resolve(id);
            clearFolder();
            Files.createDirectories(folder);
            start();
        }

        /** 重新开服：记录存盘再读回来，其他的都从头开始。 */
        void restart() {
            saved = OrderSavedData.Companion.load(saved.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
            start();
        }

        private void start() { board = new OrderBoard(level.getServer(), folder, saved, "cq_orders_" + id, () -> new OrderTime(day, millis, ZONE)); }

        void write(String name, String json) throws IOException {
            Files.writeString(folder.resolve(name + ".json"), json.replace('\'', '"'));
            board.load();
        }

        OrderSavedData.Group group(String name) { return saved.getGroups().get(name); }
        String key(String name, int serial, int index) { return OrderFile.Companion.base(name) + "/" + serial + "/" + index; }
        Quest quest(String key) { return QuestGraphService.INSTANCE.getQuest(level, key); }

        List<Quest> open(String name) {
            return board.rows().stream().filter(row -> row.getName().equals(name)).findFirst().orElseThrow().getOpen();
        }

        private void clearFolder() throws IOException {
            if (!Files.isDirectory(folder)) return;
            try (var files = Files.list(folder)) {
                for (Path file : files.toList()) Files.delete(file);
            }
        }

        @Override
        public void close() throws IOException {
            clearFolder();
            Files.deleteIfExists(folder);
            run(level, false, batch -> ServerQuestFile.INSTANCE.getAllChapters().forEach(chapter -> {
                chapter.getQuests().stream().filter(quest -> quest.getTags().contains("cq_orders_" + id)).forEach(quest -> batch.remove(quest.getCodeString()));
                if (chapter.getTags().contains("cq_orders_" + id)) batch.remove(chapter.getCodeString());
            }));
        }
    }

    private static ParcelTask parcel(Quest quest, int index) { return (ParcelTask) List.copyOf(quest.getTasks()).get(index); }
    private static ParcelTask parcel(Quest quest) { return parcel(quest, 0); }
    private static String item(Quest quest) { return parcel(quest).getItemStack().getItem().toString(); }
    private static TeamData team(ServerPlayer player) { return ServerQuestFile.INSTANCE.getOrCreateTeamData(player); }
    private static boolean closed(Quest quest) { return OrderMarks.closed(quest); }

    private static long pending(ServerPlayer player, ParcelTask task) {
        return TaskDeliverySavedData.Companion.get(player.server.overworld()).getPendingAmount(team(player).getTeamId(), task.id);
    }

    private static void send(ServerPlayer player, String npc, Item item, int amount) {
        var contents = new SimpleContainer(4);
        contents.setItem(0, new ItemStack(item, amount));
        var mail = ParcelItem.getParcel(contents, false, player.getGameProfile().getName());
        DataManager.INSTANCE.matchParcelTaskItem(player, mail, mail.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY), npc);
    }

    /** 给队伍一个远处的邮箱，不用真的放方块。 */
    private static void mailbox(Fixture fixture, UUID team) {
        PlatformHelper.setMailboxData(team, fixture.level.dimension(), new BlockPos(20_000_000, 64, 26_000 + mailboxes++));
    }
    private static int mailboxes;

    private static List<OrderReceipts.Receipt> receipts(Fixture fixture) {
        return OrderReceipts.Companion.get(fixture.level.getServer()).getReceipts().stream().filter(receipt -> receipt.getMark().equals("cq_orders_" + fixture.id)).toList();
    }

    /** 底账里还记着多少个 [item]。 */
    private static int owed(Fixture fixture, Item item) {
        return receipts(fixture).stream().flatMap(receipt -> receipt.getItems().stream()).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** 截止时没有凑够的，寄来的原物退回队伍邮箱；还在路上的先等到，做完的和当场退掉的不再退。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 300)
    public static void unfinishedOrdersSendEverythingBack(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper, "returned");
        String npc = "CQOrderReturned";
        fixture.write("back", """
            { 'chapter': 'cqtest/orders/returned', 'days': 1, 'amount': 3, 'pick': 'in_order', 'orders': [
              { 'title': 'Pair', 'tasks': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:bread', 'count': 8 }, { 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:carrot', 'count': 8 }] },
              { 'title': 'Red', 'tasks': [{ 'type': 'red_packet', 'npc': '%1$s', 'item': 'minecraft:gold_nugget', 'count': 8 }] },
              { 'title': 'Done', 'tasks': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:potato', 'count': 8 }] },
              { 'title': 'Next', 'tasks': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:apple', 'count': 8 }] } ] }
            """.formatted(npc));
        helper.assertTrue(fixture.board.getProblems().isEmpty(), "Problems: " + fixture.board.getProblems());
        var times = KubeJSNpcSavedData.Companion.get(fixture.level);
        var pair = fixture.quest(fixture.key("back", 1, 1));
        var done = fixture.quest(fixture.key("back", 1, 3));

        var sender = new ContactQuestsMailMachineGameTests.Person(fixture.level);
        var host = new ContactQuestsMailMachineGameTests.Person(fixture.level);
        ServerPlayer guest = player(fixture.level);
        UUID own = party(sender).getId();
        PartyTeam hosts = party(host);
        mailbox(fixture, own);
        mailbox(fixture, hosts.getId());
        ContactQuestsAdminGameTests.join(sender);

        // 一份在路上，三份当场收下；收不下的和不是订单的都不记。
        times.setNpcData(npc, 20, false);
        send(sender, npc, Items.BREAD, 8);
        times.setNpcData(npc, 0, false);
        send(sender, npc, Items.CARROT, 5);
        var packet = new ItemStack(ItemRegistry.RED_PACKET.get());
        packet.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.GOLD_NUGGET, 3))));
        DataManager.INSTANCE.matchRedPacketTaskItem(sender, packet, npc);
        helper.assertTrue(owed(fixture, Items.BREAD) == 8 && owed(fixture, Items.CARROT) == 5 && owed(fixture, Items.GOLD_NUGGET) == 3 && receipts(fixture).size() == 2, "Not everything was recorded");

        // 自己先寄，再加入队伍：队伍凑够就算用掉，没凑够退到队伍的邮箱。
        send(guest, npc, Items.POTATO, 5);
        send(guest, npc, Items.CARROT, 4);
        ContactQuestsBoundaryTests.join(hosts, host, guest);
        helper.assertTrue(owed(fixture, Items.POTATO) == 5 && team(host).getProgress(parcel(done)) == 5, "The progress did not follow the new member");
        send(host, npc, Items.POTATO, 3);
        helper.assertTrue(team(host).isCompleted(done) && owed(fixture, Items.POTATO) == 0, "A finished order is still on record");

        // 存盘再读回来，一项不少。
        var registries = fixture.level.registryAccess();
        var saved = OrderReceipts.Companion.get(fixture.level.getServer()).save(new CompoundTag(), registries);
        helper.assertTrue(OrderReceipts.Companion.load(saved.copy(), registries).save(new CompoundTag(), registries).equals(saved), "The record changed while saving");

        fixture.board.tick();
        helper.assertTrue(receipts(fixture).size() == 3, "Open orders were returned");
        fixture.day += 24_000;
        fixture.board.tick();
        helper.assertTrue(fixture.quest(fixture.key("back", 1, 2)) == null && fixture.quest(fixture.key("back", 1, 1)) == pair, "Wrong orders were closed");
        helper.assertTrue(receipts(fixture).size() == 1 && owed(fixture, Items.BREAD) == 8 && owed(fixture, Items.CARROT) == 5, "Goods were returned while more mail is on its way: " + receipts(fixture).size());
        helper.assertTrue(told(sender, "order.returned") == 1, "The sender was not told: " + sender.heard);
        // 新一批里也有同样的订单，寄给它的不受影响。
        send(host, npc, Items.BREAD, 2);
        fixture.restart();
        fixture.board.load();

        helper.startSequence().thenExecuteAfter(30, () -> {
            helper.assertTrue(team(sender).getProgress(parcel(pair)) == 8 && !team(sender).isCompleted(pair), "The parcel did not arrive");
            for (int i = 0; i < 3; i++) fixture.board.tick();
            helper.assertTrue(fixture.quest(fixture.key("back", 1, 1)) == null && receipts(fixture).size() == 1 && owed(fixture, Items.BREAD) == 2, "The closed order was not settled");
            helper.assertTrue(told(sender, "order.returned") == 2, "The sender was not told once each time: " + sender.heard);
        }).thenExecuteAfter(40, () -> {
            helper.assertTrue(items(own, Items.BREAD) == 8 && items(own, Items.CARROT) == 5 && items(own, Items.GOLD_NUGGET) == 3,
                "Returned " + items(own, Items.BREAD) + " bread, " + items(own, Items.CARROT) + " carrots, " + items(own, Items.GOLD_NUGGET) + " nuggets");
            helper.assertTrue(items(hosts.getId(), Items.CARROT) == 4 && items(hosts.getId(), Items.POTATO) == 0 && items(hosts.getId(), Items.BREAD) == 0,
                "The other team got back " + items(hosts.getId(), Items.CARROT) + " carrots, " + items(hosts.getId(), Items.POTATO) + " potatoes, " + items(hosts.getId(), Items.BREAD) + " bread");
            finish(fixture, List.of(own, hosts.getId()), sender);
        }).thenSucceed();
    }

    private static long told(ContactQuestsMailMachineGameTests.Person person, String key) {
        return person.heard.stream().filter(line -> line.toString().contains("contactquests." + key)).count();
    }

    private static void finish(Fixture fixture, List<UUID> teams, ServerPlayer... online) {
        try {
            teams.forEach(ContactQuestsExtendedGameTests::cleanupMailbox);
            for (ServerPlayer player : online) ContactQuestsAdminGameTests.leave(player);
            fixture.close();
            OrderReceipts.Companion.get(fixture.level.getServer()).getReceipts().removeIf(receipt -> receipt.getMark().equals("cq_orders_" + fixture.id));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 一直没上线的人不会丢掉奖励：旧订单移走后，等本人上线再放回来，每份只能领一次。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 300)
    public static void offlineMembersGetOrderRewardsLater(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper, "offline");
        String npc = "CQOrderOffline";
        // 作者允许重复做，截止后仍然不能重来。
        fixture.write("late", """
            { 'chapter': 'cqtest/orders/offline', 'hours': 24, 'pick': 'in_order', 'orders': [
              { 'title': 'Late', 'canRepeat': true, 'tasks': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:apple', 'count': 8 }],
                'rewards': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:emerald', 'count': 2 }, { 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:diamond', 'auto': 'disabled' },
                  { 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:lapis_lazuli', 'count': 3, 'team_reward': true }] },
              { 'title': 'Next', 'tasks': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:bread', 'count': 8 }] } ] }
            """.formatted(npc));
        helper.assertTrue(fixture.board.getProblems().isEmpty(), "Problems: " + fixture.board.getProblems());
        KubeJSNpcSavedData.Companion.get(fixture.level).setNpcData(npc, 0, false);
        String key = fixture.key("late", 1, 1);
        var quest = fixture.quest(key);
        long id = quest.id;

        // 甲队：队长在线，两名队员不在，其中一人之后离队。乙队全员不在。丙队当场全部领完。
        var people = new ArrayList<ContactQuestsMailMachineGameTests.Person>();
        for (int i = 0; i < 6; i++) people.add(new ContactQuestsMailMachineGameTests.Person(fixture.level));
        var owner = people.get(0);
        var mate = people.get(1);
        var leaver = people.get(2);
        var chief = people.get(3);
        var helperMate = people.get(4);
        var quick = people.get(5);
        PartyTeam first = party(owner), second = party(chief), third = party(quick);
        ContactQuestsBoundaryTests.join(first, owner, mate);
        ContactQuestsBoundaryTests.join(first, owner, leaver);
        ContactQuestsBoundaryTests.join(second, chief, helperMate);
        for (var team : List.of(first, second, third)) mailbox(fixture, team.getId());
        for (var player : List.of(owner, quick)) ContactQuestsAdminGameTests.join(player);
        var file = ServerQuestFile.INSTANCE;
        for (var player : List.of(owner, quick)) file.withPlayerContext(player, () -> team(player).setProgress(parcel(quest), 8));
        team(chief).setProgress(parcel(quest), 8);
        var time = team(mate).getCompletedTime(id).orElseThrow();

        fixture.board.refresh("late");
        for (var player : List.of(owner, quick)) claim(player, quest, Items.DIAMOND);
        helper.assertTrue(team(owner).isCompleted(quest) && team(quick).isCompleted(quest), "Claiming the last reward started a closed order again");
        fixture.millis += 13 * 24 * OrderPeriod.HOUR;
        fixture.board.tick();
        helper.assertTrue(fixture.quest(key) == quest && quest.isVisible(team(mate)) && !quest.isVisible(team(quick)), "Removed too early");
        fixture.millis += 2 * 24 * OrderPeriod.HOUR;
        fixture.board.tick();
        var owed = fixture.group("late").getOwed();
        helper.assertTrue(fixture.quest(key) == null && owed.size() == 1 && owed.get(0).getDebts().size() == 5, "The order was not put aside with five unclaimed rewards");
        for (var player : List.of(owner, chief, quick)) helper.assertTrue(team(player).getCompletedTime(id).isEmpty() && team(player).getStartedTime(id).isEmpty(), "The old completion was left behind");

        // 没有人上线就一直等着，重启也一样。
        fixture.restart();
        fixture.board.load();
        fixture.millis += 100 * 24 * OrderPeriod.HOUR;
        fixture.board.tick();
        helper.assertTrue(fixture.quest(key) == null && fixture.group("late").getOwed().get(0).getDebts().size() == 5, "The rewards were forgotten after a restart");
        first.leave(leaver.getUUID());
        UUID alone = team(leaver).getTeamId();
        mailbox(fixture, alone);

        ContactQuestsAdminGameTests.join(mate);
        fixture.board.tick();
        var back = fixture.quest(key);
        helper.assertTrue(back != null && closed(back) && back.id == id && !team(mate).isCompleted(back), "The order did not come back first");
        fixture.board.tick();
        helper.assertTrue(team(mate).getCompletedTime(id).orElseThrow().equals(time) && back.isVisible(team(mate)) && told(mate, "order.rewards_back") == 1, "The order did not come back as finished");
        back.getRewards().forEach(reward -> helper.assertTrue(team(owner).isRewardClaimed(owner.getUUID(), reward), "The owner could claim twice: " + reward));
        helper.assertTrue(!reward(back, Items.DIAMOND).isTeamReward() && !team(mate).isRewardClaimed(mate.getUUID(), reward(back, Items.DIAMOND)) && team(mate).isRewardClaimed(mate.getUUID(), reward(back, Items.EMERALD)), "Wrong rewards for the member who was away");
        for (var player : List.of(chief, quick, leaver)) helper.assertTrue(!team(player).isCompleted(back) && !back.isVisible(team(player)), "Another team could claim again");
        fixture.board.tick();
        helper.assertTrue(fixture.quest(key) == back, "The order left before its reward was claimed");
        claim(mate, back, Items.DIAMOND);
        fixture.board.tick();
        helper.assertTrue(fixture.quest(key) == null && fixture.group("late").getOwed().get(0).getDebts().size() == 4 && team(mate).getCompletedTime(id).isEmpty(), "The order stayed after the last claim");

        // 离队的人在自己的队伍里拿到；整队的那份，任何一名队员上线都行。
        for (var player : List.of(leaver, helperMate)) ContactQuestsAdminGameTests.join(player);
        for (int i = 0; i < 2; i++) fixture.board.tick();
        for (var player : List.of(leaver, helperMate)) claim(player, fixture.quest(key), Items.DIAMOND);
        fixture.board.tick();
        helper.assertTrue(fixture.quest(key) == null && fixture.group("late").getOwed().get(0).getDebts().size() == 1, "The wrong rewards are left");
        // 队长领取之前又下线：继续记着。
        ContactQuestsAdminGameTests.join(chief);
        for (int i = 0; i < 2; i++) fixture.board.tick();
        ContactQuestsAdminGameTests.leave(chief);
        fixture.millis += 15 * 24 * OrderPeriod.HOUR;
        fixture.board.tick();
        helper.assertTrue(fixture.quest(key) == null && fixture.group("late").getOwed().get(0).getDebts().size() == 1, "A reward was lost when its owner left again");
        ContactQuestsAdminGameTests.join(chief);
        for (int i = 0; i < 2; i++) fixture.board.tick();
        claim(chief, fixture.quest(key), Items.DIAMOND);
        for (int i = 0; i < 3; i++) fixture.board.tick();
        helper.assertTrue(fixture.quest(key) == null && fixture.group("late").getOwed().isEmpty(), "Something is still owed");

        helper.startSequence().thenExecuteAfter(40, () -> {
            var expected = java.util.Map.of(first.getId(), List.of(4, 2, 3), alone, List.of(2, 1, 0), second.getId(), List.of(4, 2, 3), third.getId(), List.of(2, 1, 3));
            expected.forEach((team, counts) -> helper.assertTrue(counts.equals(List.of(items(team, Items.EMERALD), items(team, Items.DIAMOND), items(team, Items.LAPIS_LAZULI))),
                "Expected " + counts + " but found " + items(team, Items.EMERALD) + ", " + items(team, Items.DIAMOND) + ", " + items(team, Items.LAPIS_LAZULI)));
            finish(fixture, List.copyOf(expected.keySet()), people.toArray(ServerPlayer[]::new));
        }).thenSucceed();
    }

    private static Reward reward(Quest quest, Item item) {
        return quest.getRewards().stream().filter(reward -> ((ParcelReward) reward).getItem().is(item)).findFirst().orElseThrow();
    }

    private static void claim(ServerPlayer player, Quest quest, Item item) { team(player).claimReward(player, reward(quest, item), false); }

    /** 攒了很多的话分批放回来，不把任务书塞满。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void returnedOrdersComeBackInPortions(GameTestHelper helper) throws Exception {
        try (var fixture = new Fixture(helper, "portions")) {
            var orders = new ArrayList<String>();
            for (int i = 1; i <= 12; i++) orders.add("{ 'title': 'Order " + i + "', 'tasks': [{ 'type': 'parcel', 'npc': 'CQOrderPortions', 'item': 'minecraft:apple', 'count': " + i + " }], "
                + "'rewards': [{ 'type': 'parcel', 'npc': 'CQOrderPortions', 'item': 'minecraft:diamond', 'auto': 'disabled' }] }");
            fixture.write("many", "{ 'hours': 24, 'amount': 12, 'orders': [" + String.join(", ", orders) + "] }");
            var player = new ContactQuestsMailMachineGameTests.Person(fixture.level);
            for (Quest quest : fixture.open("many")) team(player).setProgress(parcel(quest), 12);
            fixture.write("many", "{ 'hours': 24, 'enabled': false, 'orders': [" + String.join(", ", orders) + "] }");
            fixture.millis += 15 * 24 * OrderPeriod.HOUR;
            fixture.board.tick();
            helper.assertTrue(fixture.group("many").getLive().isEmpty() && fixture.group("many").getOwed().size() == 12, "The orders were not put aside");
            ContactQuestsAdminGameTests.join(player);
            try {
                int claimed = 0;
                for (int expected : new int[] {10, 2}) {
                    for (int i = 0; i < 3; i++) fixture.board.tick();
                    var back = java.util.stream.IntStream.rangeClosed(1, 12).mapToObj(i -> fixture.quest(fixture.key("many", 1, i))).filter(java.util.Objects::nonNull).toList();
                    helper.assertTrue(back.size() == expected && back.stream().map(quest -> quest.getX() + "," + quest.getY()).distinct().count() == expected, "Expected " + expected + " orders but found " + back.size());
                    for (Quest quest : back) if (team(player).isCompleted(quest)) {
                        claim(player, quest, Items.DIAMOND);
                        claimed++;
                    }
                }
                for (int i = 0; i < 2; i++) fixture.board.tick();
                helper.assertTrue(claimed == 12 && fixture.group("many").getLive().isEmpty() && fixture.group("many").getOwed().isEmpty(), "Claimed " + claimed);
            } finally {
                ContactQuestsAdminGameTests.leave(player);
            }
        }
        helper.succeed();
    }

    private static String pool(String npc, String settings, String... items) {
        var orders = new ArrayList<String>();
        for (String item : items) orders.add("{ 'item': 'minecraft:" + item + "', 'count': 8 }");
        return "{ " + settings + ", 'common': { 'template': 'send_item', 'npc': '" + npc + "' }, 'orders': [" + String.join(", ", orders) + "] }";
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void rotatingOrdersFollowTheirFile(GameTestHelper helper) throws Exception {
        try (var fixture = new Fixture(helper, "file")) {
            // 自带的示例只要启用就能用。
            fixture.write("daily_orders", StarterFiles.INSTANCE.orders());
            helper.assertTrue(fixture.board.getProblems().isEmpty() && fixture.board.rows().isEmpty(), "The example is not idle: " + fixture.board.getProblems());
            fixture.write("daily_orders", StarterFiles.INSTANCE.orders().replace("\"enabled\": false", "\"enabled\": true").replace("\"daily_orders\"", "\"cqtest/orders/file\""));
            var orders = fixture.open("daily_orders");
            helper.assertTrue(fixture.board.getProblems().isEmpty() && orders.size() == 3, "The example does not work: " + fixture.board.getProblems() + orders);
            var chapter = orders.get(0).getChapter();
            helper.assertTrue(orders.stream().allMatch(quest -> quest.getChapter() == chapter) && chapter == QuestGraphService.INSTANCE.getChapter(fixture.level, "cqtest/orders/file"), "Wrong chapter");
            helper.assertTrue(Set.of("每日订单", "Daily orders").contains(chapter.getRawTitle()), "Chapter title: " + chapter.getRawTitle());
            helper.assertTrue(orders.stream().map(ContactQuestsOrderGameTests::item).distinct().count() == 3, "An order was drawn twice");
            helper.assertTrue(orders.stream().map(quest -> quest.getX() + "," + quest.getY()).toList().equals(List.of("0.0,0.0", "1.5,0.0", "3.0,0.0")), "The orders are not lined up");

            // 完整写法、按顺序出、样板里的多个任务、自选奖励，以及排在别人的任务下面。
            run(fixture.level, false, batch -> {
                batch.chapter("cqtest/orders/file2", java.util.Map.of("title", "Own title"));
                batch.quest("cqtest/orders/file2", "cqtest/orders/file2/mine", java.util.Map.of("x", 0, "y", 3));
            });
            fixture.write("shop", """
                { 'chapter': 'cqtest/orders/file2', 'title': 'Ignored', 'hours': 24, 'amount': 3, 'pick': 'in_order',
                  'common': { 'template': 'either_or', 'firstNpc': 'CQOrderA', 'secondNpc': 'CQOrderB' },
                  'orders': [
                    { 'firstItem': 'minecraft:apple', 'secondItem': 'minecraft:bread' },
                    { 'title': 'Full', 'subtitle': 'Hello', 'tags': ['own'], 'tasks': [{ 'type': 'parcel', 'npc': 'CQOrderA', 'item': 'minecraft:carrot', 'count': 4 }],
                      'rewards': [{ 'type': 'parcel', 'npc': 'CQOrderA', 'item': 'minecraft:emerald' }, { 'type': 'parcel', 'npc': 'CQOrderA', 'item': 'minecraft:stick', 'auto': 'disabled' }] },
                    { 'template': 'choice_reward', 'npc': 'CQOrderA', 'item': 'minecraft:potato' }
                  ] }
                """);
            helper.assertTrue(fixture.board.getProblems().isEmpty(), "Problems: " + fixture.board.getProblems());
            var shop = fixture.open("shop");
            helper.assertTrue(shop.stream().map(quest -> item(quest) + "@" + quest.getX() + "," + quest.getY()).toList().equals(List.of(
                "minecraft:apple@0.0,4.5", "minecraft:bread@1.5,4.5", "minecraft:carrot@3.0,4.5", "minecraft:potato@4.5,4.5")), "Order of the shop: " + shop.stream().map(quest -> item(quest) + "@" + quest.getX() + "," + quest.getY()).toList());
            helper.assertTrue(shop.get(0).getChapter().getRawTitle().equals("Own title"), "The chapter of the author was changed");
            var full = shop.get(2);
            helper.assertTrue(full.getRewards().stream().map(reward -> reward.getAutoClaimType()).toList().equals(List.of(RewardAutoClaim.ENABLED, RewardAutoClaim.DISABLED))
                && shop.get(3).getRewards().iterator().next().getAutoClaimType() != RewardAutoClaim.ENABLED && ((ParcelReward) full.getRewards().iterator().next()).getTargetAddressee().equals("CQOrderA"), "Wrong automatic rewards");
            helper.assertTrue(full.getTags().contains("own"), "Lost the tags of the author: " + full.getTags());

            // 截止时间随任务走，两边都能读到。
            var dayNote = OrderMarks.note(orders.get(0), fixture.day, fixture.millis);
            helper.assertTrue(dayNote != null && dayNote.getString().contains("19 min 35 s"), "Deadline in game: " + (dayNote == null ? null : dayNote.getString()));
            var hourNote = OrderMarks.note(full, fixture.day, fixture.millis);
            helper.assertTrue(hourNote != null && hourNote.getString().contains("8 h 30 min"), "Deadline in real time: " + (hourNote == null ? null : hourNote.getString()));
            helper.assertTrue(OrderMarks.note(full, 0, fixture.millis + 9 * OrderPeriod.HOUR).getString().equals(Component.translatable("contactquests.order.closing").getString()), "No hint at the deadline");
            helper.assertTrue(OrderMarks.note(fixture.quest("cqtest/orders/file2/mine"), 0, 0) == null, "An ordinary quest got a deadline");

            // 再读一次什么都不变；进度也还在。
            var player = player(fixture.level);
            team(player).addProgress(parcel(full), 2);
            fixture.board.load();
            fixture.board.tick();
            helper.assertTrue(fixture.open("shop").equals(shop) && fixture.open("daily_orders").equals(orders) && team(player).getProgress(parcel(full)) == 2, "Reading the files again changed the orders");
            helper.assertTrue(!DataManager.targetsDirty, "Reading the files left the mail index out of date");
            run(fixture.level, false, batch -> batch.remove("cqtest/orders/file2"));
        }
        helper.succeed();
    }

    /** 文档里可以照抄的文件都要能用。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void documentedOrderFiles(GameTestHelper helper) throws Exception {
        var documents = FMLPaths.GAMEDIR.get().resolve("contactquests-documented-orders");
        try (var fixture = new Fixture(helper, "documents"); var files = Files.list(documents)) {
            int count = 0;
            for (Path file : files.toList()) {
                fixture.write("page" + count, Files.readString(file).replace("\"village_orders\"", "\"cqtest/orders/page" + count + "\""));
                helper.assertTrue(fixture.board.getProblems().isEmpty() && fixture.open("page" + count++).size() == 3, file.getFileName() + ": " + fixture.board.getProblems());
            }
            helper.assertTrue(count == 2, "Expected one file on each page, found " + count);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void rotatingOrdersChangeOnTime(GameTestHelper helper) throws Exception {
        try (var fixture = new Fixture(helper, "time")) {
            fixture.write("turns", pool("CQOrderTime", "'days': 2, 'amount': 2, 'pick': 'in_order'", "apple", "bread", "carrot"));
            helper.assertTrue(fixture.open("turns").stream().map(ContactQuestsOrderGameTests::item).toList().equals(List.of("minecraft:apple", "minecraft:bread")), "Wrong first orders");
            var player = player(fixture.level);
            team(player).addProgress(parcel(fixture.quest(fixture.key("turns", 1, 1))), 3);

            // 第 100、101 天是同一批，天亮才换。
            fixture.day = 24_000 * 102 - 1;
            fixture.board.tick();
            helper.assertTrue(fixture.group("turns").getSerial() == 1, "Changed too early");
            fixture.day++;
            fixture.board.tick();
            helper.assertTrue(fixture.quest(fixture.key("turns", 1, 1)) == null && fixture.quest(fixture.key("turns", 1, 2)) == null, "The old orders are still there");
            var second = fixture.open("turns");
            helper.assertTrue(second.stream().map(ContactQuestsOrderGameTests::item).toList().equals(List.of("minecraft:carrot", "minecraft:apple")), "The orders do not take turns");
            helper.assertTrue(second.stream().allMatch(quest -> team(player).getProgress(parcel(quest)) == 0), "A new order started with old progress");

            // 重启后还是这一批，不会重新抽，也不会提前或推迟。
            long due = fixture.group("turns").getDue();
            fixture.day += 20_000;
            fixture.restart();
            fixture.board.load();
            helper.assertTrue(fixture.open("turns").equals(second) && fixture.group("turns").getDue() == due && fixture.group("turns").getSerial() == 2, "The orders changed after a restart");

            // 别的存档用过同一份任务书：缺的补回来，不属于这里的去掉。
            run(fixture.level, false, batch -> {
                batch.remove(fixture.key("turns", 2, 1));
                batch.quest(second.get(0).getChapter().getCodeString(), fixture.key("turns", 77, 1), java.util.Map.of("tags", List.of("cq_orders_time")));
            });
            fixture.restart();
            fixture.board.load();
            helper.assertTrue(fixture.open("turns").size() == 2 && item(fixture.open("turns").get(0)).equals("minecraft:carrot") && fixture.quest(fixture.key("turns", 77, 1)) == null, "The quest book was not repaired");

            // 关服跨过好几个周期，开服后只换一次，而且仍然对齐。
            fixture.day = 24_000 * 131 + 7;
            fixture.restart();
            fixture.board.load();
            fixture.board.tick();
            helper.assertTrue(fixture.group("turns").getSerial() == 3 && fixture.group("turns").getDue() == 24_000 * 132, "Changed " + fixture.group("turns").getSerial() + " times, next at " + fixture.group("turns").getDue());

            // 时间被往回调：不换，只重新算截止时间。
            fixture.day = 1000;
            fixture.board.tick();
            helper.assertTrue(fixture.group("turns").getSerial() == 3 && fixture.group("turns").getDue() == 48_000
                && fixture.open("turns").get(0).getTags().contains("cq_order_day_2"), "Time was set back: " + fixture.open("turns").get(0).getTags());

            // 改了周期也只重新算；立刻更换不影响下次更换的时间。
            fixture.write("turns", pool("CQOrderTime", "'hours': 6, 'amount': 2, 'pick': 'in_order'", "apple", "bread", "carrot"));
            due = fixture.group("turns").getDue();
            helper.assertTrue(fixture.group("turns").getSerial() == 3 && due == LocalDateTime.of(2030, 1, 2, 18, 0).atZone(ZONE).toInstant().toEpochMilli(), "Wrong time after changing the period");
            helper.assertTrue(fixture.board.refresh("turns").isEmpty() && fixture.group("turns").getSerial() == 4 && fixture.group("turns").getDue() == due, "Refreshing did not work");
            fixture.millis = due;
            fixture.board.tick();
            helper.assertTrue(fixture.group("turns").getSerial() == 5, "Real hours do not change the orders");

            // 停用后收走，章节空了也收走；再启用时接着往下编号，不会用到旧键名。
            fixture.write("turns", pool("CQOrderTime", "'enabled': false, 'days': 1", "apple"));
            helper.assertTrue(fixture.group("turns").getLive().isEmpty() && fixture.board.rows().isEmpty(), "Disabled orders are still there");
            helper.assertTrue(QuestGraphService.INSTANCE.getChapter(fixture.level, OrderFile.Companion.base("turns")) == null, "An empty chapter was left behind");
            fixture.write("turns", pool("CQOrderTime", "'days': 1", "apple"));
            helper.assertTrue(fixture.group("turns").getSerial() == 7 && fixture.open("turns").size() == 1, "Enabling again gave serial " + fixture.group("turns").getSerial());
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void orderPeriodsStayAligned(GameTestHelper helper) {
        record Case(int hours, LocalDateTime now, LocalDateTime next, ZoneId zone) {}
        var newYork = ZoneId.of("America/New_York");
        for (var test : List.of(
            new Case(24, LocalDateTime.of(2030, 1, 2, 0, 0), LocalDateTime.of(2030, 1, 3, 0, 0), ZONE),
            new Case(24, LocalDateTime.of(2030, 1, 2, 23, 59), LocalDateTime.of(2030, 1, 3, 0, 0), ZONE),
            // 2030-01-02 是星期三，下一个星期一是 7 日。
            new Case(168, LocalDateTime.of(2030, 1, 2, 12, 0), LocalDateTime.of(2030, 1, 7, 0, 0), ZONE),
            new Case(168, LocalDateTime.of(2030, 1, 7, 0, 0), LocalDateTime.of(2030, 1, 14, 0, 0), ZONE),
            new Case(6, LocalDateTime.of(2030, 1, 2, 5, 0), LocalDateTime.of(2030, 1, 2, 6, 0), ZONE),
            new Case(1, LocalDateTime.of(2030, 1, 2, 5, 0), LocalDateTime.of(2030, 1, 2, 6, 0), ZONE),
            // 夏令时开始和结束的那天只有 23 或 25 小时，仍然在零点更换。
            new Case(24, LocalDateTime.of(2030, 3, 10, 1, 0), LocalDateTime.of(2030, 3, 11, 0, 0), newYork),
            new Case(24, LocalDateTime.of(2030, 11, 3, 0, 0), LocalDateTime.of(2030, 11, 4, 0, 0), newYork)
        )) {
            var time = new OrderTime(0, test.now().atZone(test.zone()).toInstant().toEpochMilli(), test.zone());
            var period = new OrderPeriod(false, test.hours());
            long next = period.next(time);
            helper.assertTrue(next == test.next().atZone(test.zone()).toInstant().toEpochMilli(), test + " gave " + java.time.Instant.ofEpochMilli(next).atZone(test.zone()));
            helper.assertTrue(!period.tooFar(next, time), "A normal deadline looks wrong: " + test);
        }
        var days = new OrderPeriod(true, 3);
        helper.assertTrue(days.next(new OrderTime(0, 0, ZONE)) == 72_000 && days.next(new OrderTime(71_999, 0, ZONE)) == 72_000 && days.next(new OrderTime(72_000, 0, ZONE)) == 144_000, "Wrong in-game days");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void orderDrawsAreWeightedAndVaried(GameTestHelper helper) {
        var file = OrderFile.Companion.parse("draw", """
            { "days": 1, "amount": 2, "common": { "template": "send_item", "npc": "CQOrderDraw" }, "orders": [
              { "item": "minecraft:apple", "weight": 8 }, { "item": "minecraft:bread" }, { "item": "minecraft:carrot" }, { "item": "minecraft:potato" }, { "item": "minecraft:cod" } ] }
            """);
        var random = RandomSource.create(42);
        var first = new TreeMap<String, Integer>();
        for (int i = 0; i < 4000; i++) {
            var drawn = OrderBoard.Companion.draw(file, 0, Set.of(), random);
            helper.assertTrue(drawn.size() == 2 && drawn.get(0) != drawn.get(1), "The same order was drawn twice");
            first.merge(drawn.get(0).getText(), 1, Integer::sum);
        }
        int apple = first.get(file.getOrders().get(0).getText());
        // 期望值是 4000 × 8 / 12 ≈ 2667，标准差约 30。
        helper.assertTrue(first.size() == 5 && apple > 2500 && apple < 2830, "Weights are not respected: " + first);

        Set<String> last = Set.of();
        for (int i = 0; i < 200; i++) {
            var drawn = OrderBoard.Companion.draw(file, 0, last, random).stream().map(OrderFile.Order::getText).toList();
            for (String text : drawn) helper.assertTrue(!last.contains(text), "An order appeared twice in a row");
            last = new HashSet<>(drawn);
        }
        // 剩下的不够时才会用到上一批的。
        var most = file.getOrders().stream().limit(4).map(OrderFile.Order::getText).collect(java.util.stream.Collectors.toSet());
        var drawn = OrderBoard.Companion.draw(file, 0, most, random);
        helper.assertTrue(drawn.size() == 2 && drawn.get(0) == file.getOrders().get(4) && drawn.get(1) != drawn.get(0), "Not enough new orders");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 300)
    public static void ordersCountMailSentBeforeTheDeadline(GameTestHelper helper) throws Exception {
        var fixture = new Fixture(helper, "transit");
        String npc = "CQOrderTransit";
        fixture.write("post", """
            { 'chapter': 'cqtest/orders/transit', 'days': 1, 'amount': 2, 'pick': 'in_order', 'orders': [
              { 'title': 'Simple', 'tasks': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:apple', 'count': 8 }],
                'rewards': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:emerald', 'count': 2 }, { 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:diamond', 'team_reward': true }] },
              { 'title': 'Double', 'tasks': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:bread', 'count': 8 }, { 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:carrot', 'count': 8 }] },
              { 'title': 'Third', 'tasks': [{ 'type': 'parcel', 'npc': '%1$s', 'item': 'minecraft:potato', 'count': 8 }] }
            ] }
            """.formatted(npc));
        helper.assertTrue(fixture.board.getProblems().isEmpty(), "Problems: " + fixture.board.getProblems());
        KubeJSNpcSavedData.Companion.get(fixture.level).setNpcData(npc, 20, false);
        String simpleKey = fixture.key("post", 1, 1), doubleKey = fixture.key("post", 1, 2);
        var simple = fixture.quest(simpleKey);
        var pair = fixture.quest(doubleKey);

        var early = player(fixture.level);
        var offline = player(fixture.level);
        var late = player(fixture.level);
        var places = new ArrayList<BlockPos>();
        var teams = new ArrayList<UUID>();
        for (var player : List.of(early, offline, late)) {
            teams.add(party(player).getId());
            places.add(new BlockPos(20_000_000, 64, 24_000 + places.size()));
            PlatformHelper.setMailboxData(teams.getLast(), fixture.level.dimension(), places.getLast());
        }
        // 只给这一个人接上连接，当作在线的玩家。
        var channel = net.minecraft.network.Connection.class.getDeclaredField("channel");
        channel.setAccessible(true);
        channel.set(early.connection.getConnection(), new io.netty.channel.embedded.EmbeddedChannel());
        ContactQuestsAdminGameTests.join(early);
        send(early, npc, Items.APPLE, 8);
        send(early, npc, Items.BREAD, 8);
        send(offline, npc, Items.APPLE, 8);
        helper.assertTrue(pending(early, parcel(simple)) == 8 && pending(early, parcel(pair)) == 8 && pending(offline, parcel(simple)) == 8, "The parcels are not on their way");

        fixture.day += 24_000;
        fixture.board.tick();
        var orders = fixture.open("post");
        helper.assertTrue(orders.size() == 2 && item(orders.get(0)).equals("minecraft:potato") && item(orders.get(1)).equals("minecraft:apple"), "The new orders are missing");
        helper.assertTrue(fixture.quest(simpleKey) == simple && fixture.quest(doubleKey) == pair && closed(simple) && closed(pair) && !closed(orders.get(0)), "The old orders were not closed");
        helper.assertTrue(simple.getY() != orders.get(0).getY(), "Old and new orders overlap");
        helper.assertTrue(simple.isVisible(team(early)) && team(early).canStartTasks(simple), "The sender cannot see the closed order");
        helper.assertTrue(!simple.isVisible(team(late)) && !team(late).canStartTasks(simple) && team(late).getCannotStartReason(simple).getString().equals(Component.translatable("contactquests.order.closed").getString()), "Others can still see the closed order");
        helper.assertTrue(QuestAudit.Companion.run(ServerQuestFile.INSTANCE).stream().noneMatch(finding -> finding.getQuest() == simple || finding.getQuest() == pair)
            && !QuestAudit.Companion.tags(ServerQuestFile.INSTANCE).contains(OrderMarks.CLOSED), "Closed orders are reported to the author");

        // 截止后寄出的不算，寄给新订单的照常。
        send(early, npc, Items.CARROT, 8);
        send(late, npc, Items.BREAD, 8);
        send(late, npc, Items.APPLE, 8);
        helper.assertTrue(pending(early, parcel(pair, 1)) == 0 && pending(late, parcel(pair)) == 0 && pending(late, parcel(simple)) == 0, "A closed order accepted mail");
        helper.assertTrue(pending(late, parcel(orders.get(1))) == 8, "The new order takes no mail");
        helper.assertTrue(((ITeamDataExtension) team(late)).contactQuests$getForcedQuests().isEmpty(), "The wrong team keeps the old order");

        // 重启后仍然是已截止，不会重新开放。
        fixture.restart();
        fixture.board.load();
        helper.assertTrue(fixture.quest(simpleKey) == simple && closed(simple) && fixture.open("post").equals(orders), "Closed orders came back after a restart");

        helper.startSequence().thenExecuteAfter(30, () -> {
            helper.assertTrue(team(early).isCompleted(simple) && team(offline).isCompleted(simple), "Mail sent in time did not count");
            helper.assertTrue(team(early).getProgress(parcel(pair)) == 8 && !team(early).isCompleted(pair), "Wrong progress in the second order");
            simple.getRewards().forEach(reward -> helper.assertTrue(team(early).isRewardClaimed(early.getUUID(), reward), "The reward was not mailed: " + reward));
            fixture.board.tick();
            helper.assertTrue(fixture.quest(doubleKey) == null, "An order without mail on its way was kept");
            // 离线的人还没有拿到奖励，订单先留着。
            helper.assertTrue(fixture.quest(simpleKey) == simple && !simple.isVisible(team(early)) && simple.isVisible(team(offline)), "The unclaimed reward is gone");
            simple.getRewards().forEach(reward -> team(offline).claimReward(offline, reward, false));
            fixture.board.tick();
            helper.assertTrue(fixture.quest(simpleKey) == null && fixture.group("post").getLive().size() == 2, "The finished order was not removed");
            fixture.board.tick();
        }).thenExecuteAfter(40, () -> {
            for (var team : teams.subList(0, 2)) {
                helper.assertTrue(items(team, Items.EMERALD) == 2 && items(team, Items.DIAMOND) == 1, "Rewards arrived: " + items(team, Items.EMERALD) + " and " + items(team, Items.DIAMOND));
            }
            helper.assertTrue(items(teams.get(2), Items.EMERALD) == 0 && team(late).getProgress(parcel(orders.get(1))) == 8, "The current order is wrong");
            places.forEach(place -> PlatformHelper.removeMailboxData(GlobalPos.of(fixture.level.dimension(), place)));
            teams.forEach(PlatformHelper::resetMailboxContents);
            try {
                ContactQuestsAdminGameTests.leave(early);
                fixture.close();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).thenSucceed();
    }

    /** 已截止、但还有邮件在路上的订单仍然对寄件的队伍开放，寄件台不能再往里寄。 */
    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void machinesDoNotMailClosedOrders(GameTestHelper helper) throws Exception {
        try (var fixture = new Fixture(helper, "machines")) {
            var bench = new ContactQuestsMailDispatcherGameTests.Bench(helper);
            KubeJSNpcSavedData.Companion.get(fixture.level).setNpcData(bench.npc, 12_000, false);
            String file = "'amount': 1, 'days': 1, 'pick': 'in_order', 'enabled': ";
            fixture.write("bench", pool(bench.npc, file + true, "heart_of_the_sea", "echo_shard"));
            helper.assertTrue(fixture.board.getProblems().isEmpty(), "Problems: " + fixture.board.getProblems());
            var old = fixture.open("bench").get(0);
            var upgrade = new ItemStack(com.creeperyang.contactquests.registry.ModMachines.INSTANCE.getDISPATCH_UPGRADE().get());

            // 截止前寄出三个，再留一个在台子里。升级这时已经排好计划，准备继续寄给这个订单。
            bench.wraps(20, 20, 0);
            helper.assertTrue(bench.insert(new ItemStack(Items.HEART_OF_THE_SEA, 3)) == 3, "The open order refused its goods");
            bench.machine.signal(true);
            bench.machine.serverTick(bench.level);
            helper.assertTrue(pending(bench.owner, parcel(old)) == 3 && bench.wrapsLeft(19, 20, 0), "The goods were not mailed before the deadline");
            bench.set(16, upgrade);
            helper.assertTrue(bench.insert(new ItemStack(Items.HEART_OF_THE_SEA, 1)) == 1 && bench.run() == MachineState.WAITING, "The upgrade does not collect for the open order");

            fixture.day += 24_000;
            fixture.board.tick();
            var current = fixture.open("bench").get(0);
            helper.assertTrue(closed(old) && !closed(current) && team(bench.owner).canStartTasks(old) && !team(bench.owner).isCompleted(old), "The order is not waiting for its mail");
            helper.assertTrue(bench.run() == MachineState.UNWANTED && bench.insert(new ItemStack(Items.HEART_OF_THE_SEA, 4)) == 0, "The upgrade still collects for a closed order");
            push(bench);
            helper.assertTrue(pending(bench.owner, parcel(old)) == 3 && bench.get(0).getCount() == 1 && bench.wrapsLeft(19, 20, 0), "The upgrade mailed goods to a closed order");

            // 没有升级时一样，写好地址的机械动力包裹也不寄。
            bench.set(16, ItemStack.EMPTY);
            helper.assertTrue(bench.run() == MachineState.NOT_NEEDED && bench.insert(new ItemStack(Items.HEART_OF_THE_SEA, 4)) == 0, "The dispatcher still collects for a closed order");
            bench.set(ContactQuestsMailDispatcherGameTests.PARCEL, ContactQuestsMailDispatcherGameTests.pack(bench.npc, new ItemStack(Items.HEART_OF_THE_SEA, 2)));
            push(bench);
            helper.assertTrue(pending(bench.owner, parcel(old)) == 3 && bench.get(0).getCount() == 1 && bench.wrapsLeft(19, 20, 0)
                    && !bench.get(ContactQuestsMailDispatcherGameTests.PARCEL).isEmpty(), "The dispatcher mailed goods to a closed order");
            bench.set(ContactQuestsMailDispatcherGameTests.PARCEL, ItemStack.EMPTY);
            bench.set(0, ItemStack.EMPTY);

            // 说明里只提新订单，新订单照常寄。
            var text = bench.machine.run(bench.level).text().toString();
            helper.assertTrue(text.contains("echo_shard") && !text.contains("heart_of_the_sea"), "The dispatcher asks for the wrong goods: " + text);
            bench.set(16, upgrade);
            helper.assertTrue(bench.insert(new ItemStack(Items.ECHO_SHARD, 20)) == 8, "The current order was not supplied");
            bench.run();
            helper.assertTrue(pending(bench.owner, parcel(current)) == 8, "The current order got no mail");

            // 停用以后只剩已截止的订单，不再说收件人还要什么。
            bench.set(16, ItemStack.EMPTY);
            fixture.write("bench", pool(bench.npc, file + false, "heart_of_the_sea", "echo_shard"));
            helper.assertTrue(closed(current) && bench.run() == MachineState.NOT_NEEDED, "The dispatcher still asks for a closed order");
            bench.machine.getInventory().clearContent();
        }
        helper.succeed();
    }

    private static void push(ContactQuestsMailDispatcherGameTests.Bench bench) {
        bench.machine.signal(false);
        bench.machine.signal(true);
        bench.machine.serverTick(bench.level);
    }

    /** 没人来领的奖励不会让旧订单永远留着，在途的邮件会。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void closedOrdersDoNotStayForever(GameTestHelper helper) throws Exception {
        try (var fixture = new Fixture(helper, "keep")) {
            fixture.write("keep", pool("CQOrderKeep", "'hours': 1", "apple", "bread"));
            var old = fixture.open("keep").get(0);
            String key = fixture.key("keep", 1, 1);
            var done = player(fixture.level);
            party(done);
            team(done).setProgress(parcel(old), 8);
            helper.assertTrue(team(done).isCompleted(old), "The order is not complete");
            fixture.board.refresh("keep");
            helper.assertTrue(fixture.quest(key) == old && closed(old), "The unclaimed reward is gone");
            fixture.millis += 13 * 24 * OrderPeriod.HOUR;
            fixture.board.tick();
            helper.assertTrue(fixture.quest(key) == old, "Removed too early");
            TaskDeliverySavedData.Companion.get(fixture.level).addParcel(done, parcel(old).id, 100, "CQOrderKeep", 1, team(done).getTeamId());
            fixture.millis += 2 * 24 * OrderPeriod.HOUR;
            fixture.board.tick();
            helper.assertTrue(fixture.quest(key) == old, "Removed while mail is on its way");
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void brokenOrderFilesKeepTheLastVersion(GameTestHelper helper) throws Exception {
        try (var fixture = new Fixture(helper, "broken")) {
            fixture.write("shop", pool("CQOrderBroken", "'days': 1, 'pick': 'in_order'", "apple", "bread"));
            var before = fixture.open("shop");

            // 一次列出全部问题，并说清楚在哪里。
            fixture.write("shop", """
                { 'dayz': 1, 'days': 1, 'hours': 24, 'amount': 9, 'pick': 'sometimes', 'enabled': 'yes', 'orders': [
                  { 'item': 'minecraft:apple' }, { 'template': 'send_itme', 'npc': 'A', 'item': 'minecraft:apple' }, { 'template': 'send_item', 'npc': 'A' },
                  { 'key': 'mine', 'tasks': [] }, { 'weight': 0, 'tasks': [{ 'type': 'parcel' }] } ] }
                """);
            var problems = fixture.board.getProblems().get("shop");
            var expected = List.of(".*Unknown setting 'dayz'; did you mean 'days'.*", "enabled.*boolean.*", ".*days or hours.*", "pick: .*random.*in_order.*",
                "order 1: .*tasks.*template.*", "order 2: .*send_itme.*did you mean 'send_item'.*", "order 3: .*item.*", "order 4: .*key.*", "order 5: .*weight.*", "amount: .*only 5.*");
            for (String pattern : expected) helper.assertTrue(problems.stream().anyMatch(line -> line.matches(pattern)), "Not reported: " + pattern + " in " + problems);
            helper.assertTrue(problems.size() == expected.size(), "Too many problems: " + problems);
            helper.assertTrue(fixture.open("shop").equals(before) && fixture.board.inspect().get("shop").equals(problems), "A broken file changed the orders");

            // 任务内容的错误也指出是第几个订单。
            fixture.write("shop", """
                { 'days': 1, 'icon': 'minecraft:nothing_like_this', 'common': { 'template': 'send_item', 'npc': 'CQOrderBroken' }, 'orders': [
                  { 'item': 'minecraft:apple' }, { 'item': 'minecraft:aple' }, { 'title': 'x', 'sutitle': 'y', 'tasks': [{ 'type': 'parcel', 'npc': 'A', 'item': 'minecraft:apple' }] } ] }
                """);
            problems = fixture.board.getProblems().get("shop");
            helper.assertTrue(problems.size() == 3 && problems.stream().anyMatch(line -> line.startsWith("icon: ")) && problems.stream().anyMatch(line -> line.startsWith("order 2 > task 1 > item: "))
                && problems.stream().anyMatch(line -> line.startsWith("order 3 > sutitle: ") && line.contains("subtitle")), "Problems in the orders: " + problems);
            fixture.write("other", "{ 'days': 1, ");
            helper.assertTrue(fixture.board.getProblems().get("other").size() == 1 && fixture.board.rows().size() == 1, "A file that is not JSON: " + fixture.board.getProblems());

            // 文件坏着也照常更换，重启后也一样。
            fixture.day += 24_000;
            fixture.restart();
            fixture.board.load();
            helper.assertTrue(fixture.group("shop").getSerial() == 2 && item(fixture.open("shop").get(0)).equals("minecraft:bread"), "The last working version is not in use");

            // 改好就生效：已经贴出来的不动，下次更换时用新内容。
            fixture.write("shop", pool("CQOrderBroken", "'days': 1, 'pick': 'in_order'", "carrot"));
            helper.assertTrue(!fixture.board.getProblems().containsKey("shop") && item(fixture.open("shop").get(0)).equals("minecraft:bread"), "The repaired file changed current orders");
            fixture.day += 24_000;
            fixture.board.tick();
            helper.assertTrue(item(fixture.open("shop").get(0)).equals("minecraft:carrot"), "The repaired file is not in use");
            try {
                OrderFile.Companion.parse("empty", "{}");
                helper.fail("An empty file was accepted");
            } catch (OrderProblems empty) {
                helper.assertTrue(empty.getList().size() == 2, "Empty file: " + empty.getList());
            }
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

    /** 用真正的配置目录走一遍命令。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void orderCommandsListAndRefresh(GameTestHelper helper) throws Exception {
        var server = helper.getLevel().getServer();
        var folder = OrderBoard.Companion.getFolder();
        Files.createDirectories(folder);
        var good = folder.resolve("cqtest_订单.json");
        var bad = folder.resolve("cqtest_bad.json");
        var messages = new Messages();
        var admin = server.createCommandSourceStack().withSource(messages);
        var dispatcher = server.getCommands().getDispatcher();
        try {
            Files.writeString(good, pool("CQOrderCommand", "'hours': 24", "apple", "bread").replace('\'', '"'));
            Files.writeString(bad, "{ \"days\": 0 }");
            OrderBoard.Companion.load(server);
            var board = OrderBoard.Companion.getCurrent();
            helper.assertTrue(dispatcher.execute("contactquests admin orders", admin) == 1, "Orders: " + messages.lines);
            String shown = String.join("\n", messages.lines);
            helper.assertTrue(shown.contains("cqtest_订单") && shown.matches("(?s).*\\d{4}-\\d\\d-\\d\\d 00:00.*") && shown.contains("cqtest_bad") && shown.contains("days") && !shown.contains("contactquests."), "Orders: " + shown);
            String before = item(board.rows().get(0).getOpen().get(0));
            messages.lines.clear();
            helper.assertTrue(dispatcher.execute("contactquests admin orders refresh \"cqtest_订单\"", admin) == 1 && !item(board.rows().get(0).getOpen().get(0)).equals(before), "Refresh: " + messages.lines);
            helper.assertTrue(dispatcher.execute("contactquests admin orders refresh cqtest_bad", admin) == 0 && messages.lines.size() == 2, "Unknown orders: " + messages.lines);
            var suggested = dispatcher.getCompletionSuggestions(dispatcher.parse("contactquests admin orders refresh ", admin)).get().getList().stream().map(entry -> entry.getText()).toList();
            helper.assertTrue(suggested.equals(List.of("\"cqtest_订单\"")), "Suggested " + suggested);
            var found = QuestAudit.Companion.run(ServerQuestFile.INSTANCE).stream().filter(finding -> finding.getKey().equals("orders")).toList();
            helper.assertTrue(found.stream().filter(finding -> finding.getMessage().getString().contains("cqtest_bad")).count() == 2, "Validate: " + found.stream().map(finding -> finding.getMessage().getString()).toList());
        } finally {
            Files.deleteIfExists(good);
            Files.deleteIfExists(bad);
            OrderBoard.Companion.load(server);
            OrderBoard.Companion.load(server);
        }
        helper.assertTrue(OrderBoard.Companion.getCurrent().rows().isEmpty() && dispatcher.execute("contactquests admin orders", admin) == 0, "Orders are left");
        helper.succeed();
    }

    /** 时间到了、还没轮到换新的那一刻，也不再收件；之前寄出的照样算。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 300)
    public static void ordersCloseAtTheDeadlineEvenBeforeTheyChange(GameTestHelper helper) throws Exception {
        var current = OrderBoard.class.getDeclaredField("current");
        current.setAccessible(true);
        var normal = current.get(null);
        try (var fixture = new Fixture(helper, "exactdeadline")) {
            // 收件时查的是正在使用的那一块订单板，测试期间换成自己的。
            current.set(null, fixture.board);
            String npc = "CQDeadline";
            KubeJSNpcSavedData.Companion.get(fixture.level).setNpcData(npc, 200, false);
            for (String period : List.of("days", "hours")) {
                fixture.write("exact" + period, "{ '" + period + "': 1, 'orders': [{ 'tasks': [{ 'type': 'parcel', 'npc': '" + npc + "', 'item': 'minecraft:apple', 'count': 8 }] }] }");
                var sender = player(fixture.level);
                party(sender);
                var task = parcel(fixture.open("exact" + period).get(0));
                long due = fixture.group("exact" + period).getDue();
                if (period.equals("days")) fixture.day = due - 1; else fixture.millis = due - 1000;
                send(sender, npc, Items.APPLE, 1);
                helper.assertTrue(pending(sender, task) == 1, "Mail before the deadline was refused, " + period);
                if (period.equals("days")) fixture.day = due; else fixture.millis = due;
                send(sender, npc, Items.APPLE, 3);
                helper.assertTrue(!closed(task.getQuest()) && pending(sender, task) == 1, "Mail after the deadline was accepted, " + period + ": " + pending(sender, task));
                fixture.board.tick();
                helper.assertTrue(closed(task.getQuest()) && pending(sender, task) == 1 && parcel(fixture.open("exact" + period).get(0)).id != task.id, "The new batch lost the mail on its way, " + period);
                fixture.write("exact" + period, "{ 'enabled': false, '" + period + "': 1, 'orders': [{ 'tasks': [{ 'type': 'parcel', 'npc': '" + npc + "', 'item': 'minecraft:apple', 'count': 8 }] }] }");
            }
        } finally {
            current.set(null, normal);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 300)
    public static void sequentialOrdersRotateWithFixedKeys(GameTestHelper helper) throws Exception {
        try (var fixture = new Fixture(helper, "sequentialkeys")) {
            fixture.write("sequentialkeys", """
                { 'days': 1, 'orders': [{ 'requireSequentialTasks': true, 'tasks': [
                  { 'type': 'parcel', 'key': 'cqtest/fixedbread', 'npc': 'CQOrderKeys', 'item': 'minecraft:bread' },
                  { 'type': 'parcel', 'key': 'cqtest/fixedapple', 'npc': 'CQOrderKeys', 'item': 'minecraft:apple' }
                ] }] }
                """);
            var sender = player(fixture.level);
            party(sender);
            var data = team(sender);
            KubeJSNpcSavedData.Companion.get(fixture.level).setNpcData("CQOrderKeys", 0, false);
            for (int serial = 1; serial <= 4; serial++) {
                var quest = fixture.open("sequentialkeys").get(0);
                var second = parcel(quest, 1);
                send(sender, "CQOrderKeys", Items.APPLE, 1);
                helper.assertTrue(!second.isNext(data) && data.getProgress(second) == 0 && owed(fixture, Items.APPLE) == 0,
                        "Out-of-order mail was accepted");
                send(sender, "CQOrderKeys", Items.BREAD, 1);
                send(sender, "CQOrderKeys", Items.APPLE, 1);
                helper.assertTrue(data.isCompleted(quest), "The two ordered deliveries did not complete the order");
                fixture.day += 24_000;
                fixture.board.tick();
                helper.assertTrue(fixture.group("sequentialkeys").getSerial() == serial + 1 && ServerQuestFile.INSTANCE.getBase(quest.id) == null
                                && data.getCompletedTime(quest.id).isEmpty() && data.getCompletedTime(second.id).isEmpty()
                                && data.getStartedTime(quest.id).isEmpty() && data.getProgress(second.id) == 0, "Old order survived batch " + serial
                                + ": next=" + fixture.group("sequentialkeys").getSerial() + ", present=" + (ServerQuestFile.INSTANCE.getBase(quest.id) != null)
                                + ", completed=" + data.getCompletedTime(quest.id) + ", task=" + data.getCompletedTime(second.id)
                                + ", started=" + data.getStartedTime(quest.id) + ", progress=" + data.getProgress(second.id));
            }
        }
        helper.succeed();
    }
}
