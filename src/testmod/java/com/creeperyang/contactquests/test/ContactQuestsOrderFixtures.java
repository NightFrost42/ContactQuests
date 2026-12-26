package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.compat.kubejs.KubeJSNpcSavedData;
import com.creeperyang.contactquests.config.ContactConfig;
import com.creeperyang.contactquests.data.TaskDeliverySavedData;
import com.creeperyang.contactquests.order.OrderBoard;
import com.creeperyang.contactquests.order.OrderFile;
import com.creeperyang.contactquests.order.OrderMarks;
import com.creeperyang.contactquests.order.OrderReceipts;
import com.creeperyang.contactquests.order.OrderSavedData;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.flechazo.contact.common.item.ParcelItem;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 轮换订单在正常重启前后的核对：当前这一批和进度不变，已截止、还在路上的寄件送达后照样算数，奖励只发一次；
 * 不在线时错过的奖励会随旧订单一起回到任务书。
 * 单机、专用服务器和不装 KubeJS 的服务器都走这一套，全程只用 JSON 文件和真实的邮筒。
 */
final class ContactQuestsOrderFixtures {
    static final String NAME = "cq_restart", CHAPTER = "cq_restart_orders";
    private static final String NPC = "CQRestartOrder";
    /** 重启时还要走很久，保证关服前不会先送到。 */
    private static final int DELAY = 72_000;

    private ContactQuestsOrderFixtures() {}

    static void run(ServerPlayer player, String phase) {
        String id = "server.orders." + phase;
        try {
            ContactQuestsTestServerController.recordCase(id, true, switch (phase) {
                case "prepare" -> prepare(player);
                case "returned" -> returned(player);
                case "rejoin" -> rejoin(player);
                case "settled" -> settled(player);
                default -> throw new IllegalArgumentException("Unknown phase: " + phase);
            });
        } catch (Exception | LinkageError error) {
            error.printStackTrace();
            ContactQuestsTestServerController.recordCase(id, false, error.toString());
        }
    }

    private static String prepare(ServerPlayer player) throws Exception {
        require(!Boolean.getBoolean("contactquests.test.rejoin"), "The orders must be prepared before the restart");
        var level = player.server.overworld();
        var folder = OrderBoard.Companion.getFolder();
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(NAME + ".json"), """
                { "chapter": "%1$s", "title": "CQ orders across a restart", "days": 1000, "amount": 2, "pick": "in_order", "orders": [
                  { "title": "Sent in time", "tasks": [{ "type": "parcel", "npc": "%2$s", "item": "minecraft:honeycomb", "count": 8 }],
                    "rewards": [{ "type": "parcel", "npc": "%2$s", "item": "minecraft:prismarine_shard", "count": 2, "team_reward": true }] },
                  { "title": "Finished early", "tasks": [{ "type": "parcel", "npc": "%2$s", "item": "minecraft:clay_ball", "count": 4 }],
                    "rewards": [{ "type": "parcel", "npc": "%2$s", "item": "minecraft:rabbit_hide", "count": 3, "auto": "disabled" }] },
                  { "title": "Half done", "tasks": [{ "type": "parcel", "npc": "%2$s", "item": "minecraft:flint", "count": 8 }] },
                  { "title": "Not started", "tasks": [{ "type": "parcel", "npc": "%2$s", "item": "minecraft:feather", "count": 8 }] }
                ] }
                """.formatted(CHAPTER, NPC));
        OrderBoard.Companion.load(player.server);
        require(!OrderBoard.Companion.getCurrent().getProblems().containsKey(NAME), "The file was refused: " + OrderBoard.Companion.getCurrent().getProblems());

        var times = KubeJSNpcSavedData.Companion.get(level);
        boolean delays = ContactConfig.INSTANCE.getEnableDeliveryTime().get();
        ContactConfig.INSTANCE.getEnableDeliveryTime().set(true);
        try {
            times.setNpcData(NPC, 0, false);
            send(player, Items.CLAY_BALL, 4);
            require(data(player).isCompleted(quest(level, 1, 2)), "The finished order is not finished");
            times.setNpcData(NPC, DELAY, false);
            send(player, Items.HONEYCOMB, 8);
            player.server.getCommands().getDispatcher().execute("contactquests admin orders refresh " + NAME,
                    player.server.createCommandSourceStack().withSuppressedOutput());
            times.setNpcData(NPC, 0, false);
            send(player, Items.FLINT, 3);
        } finally {
            ContactConfig.INSTANCE.getEnableDeliveryTime().set(delays);
        }
        // 假装这名玩家十五天没有上线，做完的那个订单没人领奖励，已经从任务书移走。
        var group = OrderSavedData.Companion.get(player.server).getGroups().get(NAME);
        var board = OrderBoard.Companion.getCurrent();
        group.getLive().stream().filter(live -> live.getKey().equals(key(1, 2))).findFirst().orElseThrow().setClosedAt(1);
        ContactQuestsAdminGameTests.leave(player);
        try {
            board.tick();
        } finally {
            ContactQuestsAdminGameTests.join(player);
        }
        check(player, true);
        require(group.getOwed().size() == 1, "The unclaimed reward was not put aside");
        // 上线后先放回任务书，恢复完成状态留给之后真正的 tick，和平时一样。
        board.tick();
        require(quest(level, 1, 2) != null && !data(player).isCompleted(quest(level, 1, 2)), "The finished order did not come back");
        return "Two new orders are open, one is half done, a closed one still waits for its parcel, and a finished one came back with its reward";
    }

    /** 客户端领完放回来的那份奖励之后。 */
    private static String returned(ServerPlayer player) throws Exception {
        var level = player.server.overworld();
        int hides = ContactQuestsRecoveryAssertions.found(level, List.of(player), data(player).getTeamId(), NPC, Items.RABBIT_HIDE);
        require(hides == 3, "Expected 3 rabbit hides but found " + hides);
        require(OrderSavedData.Companion.get(player.server).getGroups().get(NAME).getOwed().isEmpty(), "The reward is still owed");
        check(player, true);
        Files.writeString(snapshot(), group(player).toString());
        return "The client claimed the reward of the returned order once, and the order left the quest book again";
    }

    private static String rejoin(ServerPlayer player) throws Exception {
        require(Boolean.getBoolean("contactquests.test.rejoin"), "This is not a new process");
        var before = TagParser.parseTag(Files.readString(snapshot()));
        require(before.equals(group(player)), "The orders changed across the restart:\n" + before + "\n" + group(player));
        check(player, true);

        // 剩下的路程不真的等完，改成马上送到；读写都走存档的格式。
        var level = player.server.overworld();
        long task = task(quest(level, 1, 1)).id;
        var all = TaskDeliverySavedData.Companion.get(level).save(new CompoundTag(), level.registryAccess());
        for (Tag entry : all.getList("PendingParcels", Tag.TAG_COMPOUND)) {
            var parcel = (CompoundTag) entry;
            if (parcel.getLong("taskId") != task) continue;
            require(parcel.getInt("ticks") > 0 && parcel.getInt("ticks") <= DELAY, "The parcel needs " + parcel.getInt("ticks") + " ticks");
            parcel.putInt("ticks", 1);
        }
        var deliveries = TaskDeliverySavedData.Companion.load(all, level.registryAccess());
        deliveries.setDirty();
        level.getDataStorage().set("contactquests_deliveries", deliveries);
        return "The same orders, deadline and progress after the restart; the closed order still has its parcel on the way";
    }

    private static String settled(ServerPlayer player) {
        check(player, false);
        for (int i = 0; i < 2; i++) {
            OrderBoard.Companion.load(player.server);
            OrderBoard.Companion.getCurrent().tick();
        }
        check(player, false);
        return "The parcel sent before the deadline finished the closed order after the restart; its reward was sent once and the order is gone";
    }

    /** [waiting]：已截止的那个订单还在等寄件送达；否则它已经做完并删掉。 */
    private static void check(ServerPlayer player, boolean waiting) {
        var level = player.server.overworld();
        var group = OrderSavedData.Companion.get(player.server).getGroups().get(NAME);
        var open = group.getLive().stream().filter(OrderSavedData.Live::getOpen).map(OrderSavedData.Live::getKey).toList();
        require(group.getSerial() == 2 && open.equals(List.of(key(2, 1), key(2, 2))) && group.getLive().size() == (waiting ? 3 : 2),
                "Wrong orders: " + group.getSerial() + " " + group.getLive().stream().map(OrderSavedData.Live::getKey).toList());
        for (int index = 1; index <= 2; index++) {
            var quest = quest(level, 2, index);
            require(quest != null && !OrderMarks.closed(quest) && quest.getTags().contains("cq_order_day_" + group.getDue() / 24_000), "Order " + index + " is missing or has no deadline");
            require(data(player).getProgress(task(quest)) == (index == 1 ? 3 : 0), "Progress of order " + index + ": " + data(player).getProgress(task(quest)));
        }
        require(quest(level, 1, 2) == null, "The finished order is still in the quest book");
        var closed = quest(level, 1, 1);
        require(waiting ? closed != null && OrderMarks.closed(closed) : closed == null, "The closed order: " + closed);
        if (waiting) require(TaskDeliverySavedData.Companion.get(level).getPendingAmount(data(player).getTeamId(), task(closed).id) == 8, "The parcel to the closed order is lost");
        require(recorded(player, Items.FLINT) == 3 && recorded(player, Items.HONEYCOMB) == (waiting ? 8 : 0) && recorded(player, Items.CLAY_BALL) == 0, "Wrong goods on record for a possible return");
        int rewards = ContactQuestsRecoveryAssertions.found(level, List.of(player), data(player).getTeamId(), NPC, Items.PRISMARINE_SHARD);
        require(rewards == (waiting ? 0 : 2), "Expected " + (waiting ? 0 : 2) + " prismarine shards but found " + rewards);
    }

    private static int recorded(ServerPlayer player, Item item) {
        return OrderReceipts.Companion.get(player.server).getReceipts().stream().filter(receipt -> receipt.getNpc().equals(NPC))
                .flatMap(receipt -> receipt.getItems().stream()).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static CompoundTag group(ServerPlayer player) {
        var all = OrderSavedData.Companion.get(player.server).save(new CompoundTag(), player.registryAccess());
        return all.getList("groups", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).filter(tag -> tag.getString("name").equals(NAME)).findFirst().orElseThrow();
    }

    private static void send(ServerPlayer player, Item item, int amount) {
        ContactQuestsNoKubejsFixtures.sendThroughContact(player, NPC, ParcelItem.getParcel(new SimpleContainer(new ItemStack(item, amount)), false, player.getGameProfile().getName()));
    }

    static String key(int serial, int index) { return OrderFile.Companion.base(NAME) + "/" + serial + "/" + index; }
    private static Quest quest(ServerLevel level, int serial, int index) { return QuestGraphService.INSTANCE.getQuest(level, key(serial, index)); }
    private static Task task(Quest quest) { return quest.getTasks().iterator().next(); }
    private static TeamData data(ServerPlayer player) { return ServerQuestFile.INSTANCE.getOrCreateTeamData(player); }

    private static Path snapshot() {
        var path = ContactQuestsRejoinFixtures.snapshotPath();
        return path.resolveSibling(path.getFileName().toString().replace(".json", "-orders.snbt"));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
