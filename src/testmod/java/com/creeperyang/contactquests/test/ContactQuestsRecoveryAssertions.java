package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData;
import com.creeperyang.contactquests.compat.kubejs.KubeJSNpcSavedData;
import com.creeperyang.contactquests.config.ContactConfig;
import com.creeperyang.contactquests.config.ErrorSolveType;
import com.creeperyang.contactquests.config.NpcConfigManager;
import com.creeperyang.contactquests.data.ChoiceRewardSavedData;
import com.creeperyang.contactquests.data.CollectionSavedData;
import com.creeperyang.contactquests.data.DataManager;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.data.TaskDeliverySavedData;
import com.creeperyang.contactquests.quest.reward.ParcelChoiceReward;
import com.creeperyang.contactquests.quest.reward.RedPacketReward;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.flechazo.contact.common.item.ParcelItem;
import com.flechazo.contact.common.item.PostcardItem;
import com.flechazo.contact.platform.PlatformHelper;
import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static com.creeperyang.contactquests.test.ContactQuestsQuestBatchGameTests.*;

/**
 * 同一个存档反复启动专用服务器：两名队员不停寄件、领奖、取信，脚本不停改任务，然后在随机时刻直接结束进程。
 * 再次启动时，物品、任务进度和领奖记录必须互相对得上，既不能丢，也不能多。最后一次把信件全部送完再核对一遍。
 */
public final class ContactQuestsRecoveryAssertions {
    static final int ROUND = Integer.getInteger("contactquests.test.recovery", 0);
    private static final boolean LAST = ROUND == Integer.getInteger("contactquests.test.recoveryRounds", 0);
    private static final int KILLED = 137, QUESTS = 80, START = 640;
    private static final String CHAPTER = "cqtest:recovery", NPC = "CQRecovery";
    private static final Path STAGES = Path.of("recovery-stages.txt");
    private static final Set<String> EXPECTED = Set.of("TASK", "TRANSIT", "FULL", "NPC", "CHOICE", "HELD", "LOST_WORK");

    private static final Random random = new Random(20260000L + ROUND);
    private static final List<ServerPlayer> players = new ArrayList<>();
    private static Team team;
    private static int tick, killFrom, killAt = Integer.MAX_VALUE, sinceSave, quiet;
    private static boolean killAfterMod;

    private ContactQuestsRecoveryAssertions() {}

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) throws Exception {
        try {
            start(event.getServer());
        } catch (Throwable error) {
            fail(event.getServer(), "The world could not be opened again: " + error, error);
        }
    }

    private static void start(MinecraftServer server) throws Exception {
        var level = server.overworld();
        for (int i = 1; i <= 2; i++) {
            var player = FakePlayerFactory.get(level, new GameProfile(new UUID(0x4351L, i), "CQRecovery" + i));
            // 其他模组会给在线玩家发同步包，空连接会报错；换成一个什么都不接收的连接。
            var channel = net.minecraft.network.Connection.class.getDeclaredField("channel");
            channel.setAccessible(true);
            channel.set(player.connection.getConnection(), new io.netty.channel.embedded.EmbeddedChannel());
            ((TeamManagerImpl) FTBTeamsAPI.api().getManager()).playerLoggedIn(null, player.getUUID(), player.getGameProfile().getName());
            server.getPlayerList().load(player);
            ContactQuestsAdminGameTests.join(player);
            players.add(player);
        }
        if (ROUND == 1) create(level);
        team = FTBTeamsAPI.api().getManager().getTeamForPlayer(players.get(0)).orElseThrow();
        ContactConfig.INSTANCE.getRetryInterval().set(20);
        check(level, "after starting round " + ROUND);
        if (ROUND > 1) Files.writeString(STAGES, stages(level) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        killFrom = 50 + random.nextInt(60);
        killAfterMod = random.nextBoolean();
        ContactQuestsTestServerController.recordCase("server.recovery.consistent", true, "Round " + ROUND + " opened with " + counts(level));
    }

    private static void create(ServerLevel level) throws Exception {
        var party = ContactQuestsBoundaryTests.party(players.get(0));
        ContactQuestsBoundaryTests.join(party, players.get(0), players.get(1));
        PlatformHelper.setMailboxData(party.getId(), level.dimension(), new BlockPos(20_000_000, 64, 20_000_000));
        var mailbox = PlatformHelper.getMailboxContents(party.getId());
        // 邮箱只留两格空位，其余一直占着，奖励会经常因为满箱而等待。
        for (int slot = 0; slot < mailbox.getContainerSize() - 2; slot++) mailbox.setItem(slot, new ItemStack(Items.PAPER));
        PlatformHelper.setMailboxContents(party.getId(), mailbox);
        for (var player : players) {
            for (int left = START; left > 0; left -= 64) player.getInventory().add(new ItemStack(Items.COAL, 64));
            player.getInventory().add(new ItemStack(Items.DIAMOND, 64));
        }
        var result = run(level, false, batch -> {
            batch.chapter(CHAPTER, Map.of("title", "Recovery"));
            for (int i = 0; i < QUESTS; i++) batch.quest(CHAPTER, CHAPTER + "/" + i, Map.of("title", "Job " + i,
                    "tasks", List.of(Map.of("type", "parcel", "npc", NPC, "item", "minecraft:coal", "count", 4 + i % 5 * 4)),
                    "rewards", List.of(Map.of("type", "parcel", "npc", NPC, "item", "minecraft:emerald", "count", 3),
                            Map.of("type", "red_packet", "npc", NPC, "item", "minecraft:lapis_lazuli", "count", 2, "teamReward", true),
                            Map.of("type", "parcel_choice", "npc", NPC, "tableData", Map.of("rewards", List.of(Map.of("item", "minecraft:gold_ingot", "count", 5)))))));
        });
        if (!result.getOk()) throw new IllegalStateException(result.toString());
        // 任务收不下的东西也要在路上走一段，才会到 NPC 手里。
        KubeJSNpcSavedData.Companion.get(level).setNpcData(NPC, 12, null);
        // 之后的核对都以存过一次盘为前提。
        level.getServer().saveEverything(true, false, false);
    }

    /** 和真正的自动保存一样，排在本 tick 的领奖和寄件之后、模组的 tick 处理之前。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeMod(ServerTickEvent.Post event) throws Exception {
        if (team == null) return;
        var level = event.getServer().overworld();
        tick++;
        // 任务里的 NPC 可能在开服后才登记，登记之前改的只是临时对象，所以每次都确认一遍。
        var npc = NpcConfigManager.INSTANCE.getNpcData(NPC);
        npc.setDeliveryTime(12);
        npc.getErrorSolve().get(0).setReturnType(ErrorSolveType.WITHREWARDS);
        try {
            if (!LAST || tick < 60) for (int i = 0; i < 3; i++) act(level);
            else if (tick % 5 == 0) collect(true);
            if (tick % 25 == 0) {
                if (!LAST || tick < 60) claim(level);
                level.getServer().saveEverything(true, false, false);
                sinceSave = 0;
                planKill(level);
            }
        } catch (Throwable error) {
            fail(event.getServer(), "Tick " + tick + ": " + error, error);
        }
        if (!LAST && tick == killAt && !killAfterMod) kill();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterMod(ServerTickEvent.Post event) throws Exception {
        if (team == null) return;
        var level = event.getServer().overworld();
        check(level, "in round " + ROUND + ", tick " + tick);
        if (!LAST) {
            if (tick >= killAt) kill();
            return;
        }
        if (tick < 60) return;
        quiet = stages(level).replace("HELD", "").isBlank() ? quiet + 1 : 0;
        if (tick > 1200) fail(event.getServer(), "Mail is still waiting: " + stages(level), null);
        if (quiet < 30) return;
        var seen = String.join(" ", Files.readAllLines(STAGES));
        boolean all = EXPECTED.stream().allMatch(seen::contains);
        ContactQuestsTestServerController.recordCase("server.recovery.killed_servers", all, "Stages interrupted by a kill: " + seen + "; finally " + counts(level));
        team = null;
        event.getServer().halt(false);
    }

    /** 重启后看到的是这次存盘的样子，所以每一轮都等到存盘里有还没试过的阶段，再在下次存盘之前结束。 */
    private static void planKill(ServerLevel level) throws Exception {
        if (LAST || killAt != Integer.MAX_VALUE || tick < killFrom) return;
        String tried = Files.exists(STAGES) ? Files.readString(STAGES) : "";
        boolean everything = EXPECTED.stream().allMatch(tried::contains);
        if (tick > 300 || everything || !java.util.Arrays.stream(stages(level).split(" ")).allMatch(tried::contains)) killAt = tick + random.nextInt(24);
    }

    private static void kill() throws Exception {
        if (sinceSave > 0) Files.writeString(STAGES, "LOST_WORK ", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        // 和任务管理器结束进程、断电一样：不保存，也不执行任何收尾。
        Runtime.getRuntime().halt(KILLED);
    }

    private static void fail(MinecraftServer server, String message, Throwable error) {
        if (error != null) error.printStackTrace();
        ContactQuestsTestServerController.recordCase("server.recovery.consistent", false, message);
        Runtime.getRuntime().halt(3);
    }

    private static void act(ServerLevel level) {
        sinceSave++;
        switch (random.nextInt(8)) {
            case 0, 1, 2 -> send(level);
            case 3, 4 -> claim(level);
            case 5 -> choose(level);
            case 6 -> { if (random.nextInt(4) == 0) collect(false); }
            default -> run(level, false, batch -> batch.quest(CHAPTER, CHAPTER + "/" + random.nextInt(QUESTS), Map.of("subtitle", "Edited " + tick)));
        }
    }

    private static ServerPlayer anyone() { return players.get(random.nextInt(players.size())); }

    private static Quest job(int index) { return quest(CHAPTER + "/" + index); }

    private static TeamData progress() { return ServerQuestFile.INSTANCE.getOrCreateTeamData(team); }

    private static ItemStack take(ServerPlayer player, Item item, int amount) {
        int left = amount;
        for (int slot = 0; slot < player.getInventory().getContainerSize() && left > 0; slot++) {
            var stack = player.getInventory().getItem(slot);
            if (stack.is(item)) left -= player.getInventory().removeItem(slot, left).getCount();
        }
        return left == amount ? ItemStack.EMPTY : new ItemStack(item, amount - left);
    }

    /** 煤交给任务，剩下的和钻石一起由 NPC 收着，随后面的奖励退回。 */
    private static void send(ServerLevel level) {
        var player = anyone();
        var contents = new SimpleContainer(4);
        contents.setItem(0, take(player, Items.COAL, 1 + random.nextInt(4)));
        contents.setItem(1, take(player, Items.DIAMOND, random.nextInt(4)));
        if (contents.isEmpty()) return;
        ItemStack mail = ParcelItem.getParcel(contents, false, player.getGameProfile().getName());
        if (!DataManager.INSTANCE.matchParcelTaskItem(player, mail, mail.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY), NPC)) {
            throw new IllegalStateException("The NPC refused a parcel");
        }
    }

    private static void claim(ServerLevel level) {
        var player = anyone();
        for (int i = 0; i < 10; i++) {
            var quest = job(random.nextInt(QUESTS));
            if (!progress().isCompleted(quest)) continue;
            for (var reward : quest.getRewards()) {
                if (!(reward instanceof ParcelChoiceReward) && progress().isRewardReadyToClaim(player.getUUID(), reward)) {
                    progress().claimReward(player, reward, true);
                    return;
                }
            }
        }
    }

    private static void choose(ServerLevel level) {
        var player = anyone();
        for (int i = 0; i < 10; i++) {
            var quest = job(random.nextInt(QUESTS));
            if (!progress().isCompleted(quest)) continue;
            var reward = (ParcelChoiceReward) quest.getRewards().stream().filter(ParcelChoiceReward.class::isInstance).findFirst().orElseThrow();
            if (!progress().isRewardReadyToClaim(player.getUUID(), reward)) continue;
            var store = ChoiceRewardSavedData.Companion.get(level);
            if (choices(level).stream().anyMatch(tag -> tag.getBoolean("accepted") && !tag.getBoolean("delivered")
                    && tag.getLong("reward") == reward.id && tag.getUUID("player").equals(player.getUUID()))) continue;
            var request = store.request(player, reward, 0);
            int slot = player.getInventory().getFreeSlot();
            player.getInventory().setItem(slot, PostcardItem.getPostcard(ResourceLocation.parse("contact:default"), false));
            store.prepareCard(player, reward.id, slot);
            var card = player.getInventory().removeItemNoUpdate(slot);
            if (!store.receive(player, request.getRecipient(), List.of(card), 15).isEmpty()) throw new IllegalStateException("The choice was refused");
            return;
        }
    }

    private static void collect(boolean everything) {
        var mailbox = PlatformHelper.getMailboxContents(team.getId());
        var player = anyone();
        for (int slot = 0; slot < mailbox.getContainerSize(); slot++) {
            var mail = mailbox.getItem(slot);
            if (mail.is(Items.PAPER) && !everything) continue;
            mailbox.setItem(slot, ItemStack.EMPTY);
            if (mail.is(Items.PAPER)) continue;
            for (var stack : ContactQuestsRecoveryAssertions.contents(mail)) {
                if (!player.getInventory().add(stack.copy())) throw new IllegalStateException("The inventory is full");
            }
        }
        PlatformHelper.setMailboxContents(team.getId(), mailbox);
    }

    private static List<ItemStack> contents(ItemStack mail) {
        return mail.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream().toList();
    }

    // ---------- 核对 ----------

    private static int count(ItemStack stack, Item item) {
        return (stack.is(item) ? stack.getCount() : 0) + contents(stack).stream().mapToInt(inner -> count(inner, item)).sum();
    }

    private static List<CompoundTag> list(CompoundTag tag, String name) {
        return tag.getList(name, Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    private static List<CompoundTag> choices(ServerLevel level) {
        return list(ChoiceRewardSavedData.Companion.get(level).save(new CompoundTag(), level.registryAccess()), "Requests");
    }

    /** 背包、邮箱、各队列和 NPC 手里一共有多少。 */
    private static int found(ServerLevel level, Item item) {
        var registries = level.registryAccess();
        int total = 0;
        for (var player : players) {
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) total += count(player.getInventory().getItem(slot), item);
            for (var stack : CollectionSavedData.Companion.get(level).getStacks(player.getUUID(), NPC)) total += count(stack, item);
        }
        var mailbox = PlatformHelper.getMailboxContents(team.getId());
        for (int slot = 0; slot < mailbox.getContainerSize(); slot++) total += count(mailbox.getItem(slot), item);
        for (var tag : list(RewardDeliverySavedData.Companion.get(level).save(new CompoundTag(), registries), "PendingRewards")) {
            total += count(ItemStack.parseOptional(registries, tag.getCompound("parcel")), item);
        }
        for (var tag : list(KubeJSMailQueueSavedData.Companion.get(level).save(new CompoundTag(), registries), "PendingMails")) {
            for (var stack : list(tag, "Items")) total += count(ItemStack.parseOptional(registries, stack), item);
        }
        return total;
    }

    private static void check(ServerLevel level, String when) {
        long delivered = 0, onTheWay = 0;
        int emeralds = 0, lapis = 0, gold = 0;
        for (int i = 0; i < QUESTS; i++) {
            var quest = job(i);
            if (quest == null) {
                fail(level.getServer(), "A quest is missing " + when, null);
                return;
            }
            delivered += progress().getProgress(quest.getTasks().stream().filter(ParcelTask.class::isInstance).findFirst().orElseThrow());
            for (var reward : quest.getRewards()) for (var player : players) {
                if (!progress().isRewardClaimed(player.getUUID(), reward)) continue;
                if (reward instanceof ParcelChoiceReward) gold += 5;
                else if (!(reward instanceof RedPacketReward)) emeralds += 3;
                else if (player == players.get(0)) lapis += 2;
            }
        }
        for (var tag : list(TaskDeliverySavedData.Companion.get(level).save(new CompoundTag(), level.registryAccess()), "PendingParcels")) onTheWay += tag.getLong("amount");
        var problems = new ArrayList<String>();
        compare(problems, "coal", 2L * START, found(level, Items.COAL) + delivered + onTheWay);
        compare(problems, "diamonds", 128, found(level, Items.DIAMOND));
        compare(problems, "parcel rewards", emeralds, found(level, Items.EMERALD));
        compare(problems, "red packets", lapis, found(level, Items.LAPIS_LAZULI));
        compare(problems, "chosen rewards", gold, found(level, Items.GOLD_INGOT));
        if (!problems.isEmpty()) fail(level.getServer(), String.join(", ", problems) + " " + when, null);
    }

    private static void compare(List<String> problems, String name, long expected, long found) {
        if (expected != found) problems.add(name + ": expected " + expected + " but found " + found);
    }

    /** 有哪些信件正停在半路。 */
    private static String stages(ServerLevel level) {
        var registries = level.registryAccess();
        var result = new java.util.TreeSet<String>();
        if (!list(TaskDeliverySavedData.Companion.get(level).save(new CompoundTag(), registries), "PendingParcels").isEmpty()) result.add("TASK");
        list(RewardDeliverySavedData.Companion.get(level).save(new CompoundTag(), registries), "PendingRewards").forEach(tag -> result.add(tag.getString("state")));
        if (!list(KubeJSMailQueueSavedData.Companion.get(level).save(new CompoundTag(), registries), "PendingMails").isEmpty()) result.add("NPC");
        if (choices(level).stream().anyMatch(tag -> tag.getBoolean("accepted") && !tag.getBoolean("delivered") && !tag.getBoolean("cancelled"))) result.add("CHOICE");
        if (players.stream().anyMatch(player -> CollectionSavedData.Companion.get(level).getStacks(player.getUUID(), NPC).stream().anyMatch(stack -> !stack.isEmpty()))) result.add("HELD");
        return String.join(" ", result);
    }

    private static String counts(ServerLevel level) {
        long done = java.util.stream.IntStream.range(0, QUESTS).filter(i -> progress().isCompleted(job(i))).count();
        return done + " finished quests, " + found(level, Items.EMERALD) + " emeralds, " + found(level, Items.LAPIS_LAZULI) + " lapis, "
                + found(level, Items.GOLD_INGOT) + " gold; waiting: " + stages(level);
    }
}
