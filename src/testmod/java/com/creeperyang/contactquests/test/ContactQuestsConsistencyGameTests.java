package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.data.ChoiceRewardSavedData;
import com.creeperyang.contactquests.data.MailOverview;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.data.RewardDistributionManager;
import com.creeperyang.contactquests.data.TaskDeliverySavedData;
import com.creeperyang.contactquests.quest.QuestAudit;
import com.creeperyang.contactquests.quest.QuestGraphSync;
import com.creeperyang.contactquests.quest.reward.ParcelChoiceReward;
import com.flechazo.contact.common.item.PostcardItem;
import com.flechazo.contact.platform.PlatformHelper;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.*;
import static com.creeperyang.contactquests.test.ContactQuestsQuestBatchGameTests.*;

/** 存盘时机、同时领奖、中途退队，以及大量任务和邮件时的耗时。强制结束进程的核对见 {@link ContactQuestsRecoveryAssertions}。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsConsistencyGameTests {
    private ContactQuestsConsistencyGameTests() {}

    private static final Item[] PRIZES = {Items.EMERALD, Items.GOLD_INGOT, Items.LAPIS_LAZULI, Items.COPPER_INGOT, Items.IRON_INGOT};

    /** 一个任务，五种邮寄奖励各一份；[teamReward] 决定是全队一份还是每人一份。 */
    private static void define(GameTestHelper helper, String id, String npc, boolean teamReward) {
        apply(helper, batch -> {
            batch.chapter(id, Map.of("title", "Consistency"));
            batch.quest(id, id + "/job", Map.of("title", "Job", "tasks", List.of(Map.of("type", "parcel", "npc", npc, "item", "minecraft:coal", "count", 6)),
                    "rewards", List.of(
                            Map.of("type", "parcel", "npc", npc, "item", "minecraft:emerald", "teamReward", teamReward),
                            Map.of("type", "red_packet", "npc", npc, "item", "minecraft:gold_ingot", "teamReward", teamReward),
                            Map.of("type", "parcel_random", "npc", npc, "teamReward", teamReward, "tableData", Map.of("rewards", List.of(Map.of("item", "minecraft:lapis_lazuli")))),
                            Map.of("type", "parcel_all_table", "npc", npc, "teamReward", teamReward, "tableData", Map.of("rewards", List.of(Map.of("item", "minecraft:copper_ingot")))),
                            Map.of("type", "parcel_choice", "npc", npc, "teamReward", teamReward, "tableData", Map.of("rewards", List.of(Map.of("item", "minecraft:iron_ingot")))))));
        });
        com.creeperyang.contactquests.config.NpcConfigManager.INSTANCE.getNpcData(npc).setDeliveryTime(0);
    }

    private static TeamData progress(UUID team) { return ServerQuestFile.INSTANCE.getNullableTeamData(team); }

    private static List<CompoundTag> waiting(RewardDeliverySavedData data, ServerLevel level, UUID team) {
        return data.save(new CompoundTag(), level.registryAccess()).getList("PendingRewards", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .filter(tag -> tag.hasUUID("team") && tag.getUUID("team").equals(team)).toList();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void changingQuestsDoesNotSaveProgressAhead(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().overworld();
        var player = player(level);
        UUID team = party(player).getId();
        String id = "cqtest:ahead/" + team;
        define(helper, id, "CQAhead_" + team, false);
        var file = ServerQuestFile.INSTANCE;
        var data = file.getOrCreateTeamData(team);
        data.setCompleted(quest(id + "/job").id, new Date());
        file.saveNow();
        var saved = level.getServer().getWorldPath(ServerQuestFile.FTBQUESTS_DATA).resolve(team + ".snbt");
        String before = Files.readString(saved);
        var reward = quest(id + "/job").getRewards().iterator().next();
        data.claimReward(player, reward, false);
        helper.assertTrue(data.isRewardClaimed(player.getUUID(), reward), "The reward was not claimed");

        // 脚本改了任务，任务文件立刻写盘；领奖记录要等自动保存，和邮件、背包一起写。
        run(level, false, batch -> batch.quest(id, id + "/job", Map.of("subtitle", "Edited " + team)));
        QuestGraphSync.flush();
        boolean book;
        try (var files = Files.walk(file.getFolder())) {
            book = files.filter(Files::isRegularFile).anyMatch(path -> {
                try { return Files.readString(path).contains("Edited " + team); } catch (java.io.IOException e) { return false; }
            });
        }
        helper.assertTrue(book, "The changed quest was not written");
        helper.assertTrue(Files.readString(saved).equals(before), "A claim was saved ahead of the mail; a killed server would lose the reward");
        file.saveNow();
        helper.assertTrue(!Files.readString(saved).equals(before), "The claim is never saved");
        run(level, false, batch -> batch.remove(id));
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void autosaveIncludesRewardsClaimedInTheSameTick(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().overworld();
        var player = player(level);
        UUID team = party(player).getId();
        var queue = RewardDeliverySavedData.Companion.get(level);
        RewardDistributionManager.INSTANCE.flush(level);
        queue.setDirty(false);
        helper.assertTrue(!queue.isDirty(), "Nothing is waiting, but the queue asks to be saved");
        RewardDistributionManager.INSTANCE.distribute(player, new ItemStack(Items.EMERALD, 3), "CQAutosave", false);
        RewardDistributionManager.INSTANCE.distribute(player, new ItemStack(Items.EMERALD, 2), "CQAutosave", false);
        helper.assertTrue(queue.isDirty(), "Autosave would skip rewards that were claimed a moment ago");
        helper.assertTrue(waiting(queue, level, team).size() == 1, "Rewards claimed a moment ago are missing from the save");
        RewardDistributionManager.INSTANCE.flush(level);
        helper.assertTrue(waiting(queue, level, team).size() == 1, "Saving delivered the reward twice");

        // 别的副本保存时不能把正在等待的奖励拿走。
        RewardDistributionManager.INSTANCE.distribute(player, new ItemStack(Items.EMERALD), "CQAutosave", false);
        helper.assertTrue(waiting(new RewardDeliverySavedData(), level, team).isEmpty() && waiting(queue, level, team).size() == 2, "Another queue took the reward");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void teammatesClaimingTogetherGetTheRightShare(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().overworld();
        for (boolean teamReward : new boolean[]{true, false}) {
            var owner = player(level);
            var member = player(level);
            var team = party(owner);
            join(team, owner, member);
            String id = "cqtest:share/" + team.getId(), npc = "CQShare_" + team.getId();
            var place = new BlockPos(20_000_000, 64, teamReward ? 100 : 200);
            define(helper, id, npc, teamReward);
            PlatformHelper.setMailboxData(team.getId(), level.dimension(), place);
            var data = ServerQuestFile.INSTANCE.getOrCreateTeamData(team);
            var quest = quest(id + "/job");
            data.setCompleted(quest.id, new Date());
            var store = ChoiceRewardSavedData.Companion.get(level);
            // 同一 tick 里两个人点了同一个奖励，还各点了两次。
            for (var reward : quest.getRewards()) for (ServerPlayer player : List.of(owner, member, owner, member)) {
                if (!(reward instanceof ParcelChoiceReward choice)) {
                    data.claimReward(player, reward, false);
                    continue;
                }
                try {
                    var request = store.request(player, choice, 0);
                    player.getInventory().setItem(0, PostcardItem.getPostcard(ResourceLocation.parse("contact:default"), false));
                    store.prepareCard(player, choice.id, 0);
                    store.receive(player, request.getRecipient(), List.of(player.getInventory().getItem(0).copy()), 0);
                } catch (IllegalArgumentException refused) {
                    helper.assertTrue(data.isRewardClaimed(player.getUUID(), choice), "A choice was refused too early: " + refused);
                }
            }
            RewardDistributionManager.INSTANCE.flush(level);
            for (int i = 0; i < 3; i++) RewardDeliverySavedData.Companion.get(level).tick(level);
            for (Item prize : PRIZES) helper.assertTrue(items(team.getId(), prize) == (teamReward ? 1 : 2),
                    (teamReward ? "Shared " : "Personal ") + prize + ": " + items(team.getId(), prize));
            PlatformHelper.removeMailboxData(GlobalPos.of(level.dimension(), place));
            PlatformHelper.resetMailboxContents(team.getId());
            run(level, false, batch -> batch.remove(id));
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void leavingRightAfterSubmittingKeepsTheTeamsProgress(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().overworld();
        var owner = player(level);
        var member = player(level);
        var team = party(owner);
        join(team, owner, member);
        String id = "cqtest:leave/" + team.getId(), npc = "CQLeave_" + team.getId();
        define(helper, id, npc, true);
        com.creeperyang.contactquests.config.NpcConfigManager.INSTANCE.getNpcData(npc).setDeliveryTime(3);
        var quest = quest(id + "/job");
        var task = quest.getTasks().iterator().next();
        var contents = new net.minecraft.world.SimpleContainer(4);
        contents.setItem(0, new ItemStack(Items.COAL, 6));
        ItemStack mail = com.flechazo.contact.common.item.ParcelItem.getParcel(contents, false, member.getGameProfile().getName());
        com.creeperyang.contactquests.data.DataManager.INSTANCE.matchParcelTaskItem(member, mail, mail.get(net.minecraft.core.component.DataComponents.CONTAINER), npc);
        var data = progress(team.getId());
        helper.assertTrue(data.getProgress(task) == 0 && TaskDeliverySavedData.Companion.get(level).getPendingAmount(team.getId(), task.id) == 6, "The parcel is not on its way");
        team.leave(member.getUUID());
        UUID own = FTBTeamsAPI.api().getManager().getTeamForPlayer(member).orElseThrow().getId();
        helper.assertTrue(!own.equals(team.getId()), "The member did not leave");
        for (int i = 0; i < 5; i++) TaskDeliverySavedData.Companion.get(level).tick(level);
        var alone = ServerQuestFile.INSTANCE.getOrCreateTeamData(own);
        helper.assertTrue(data.getProgress(task) == 6 && data.isCompleted(quest) && !alone.isCompleted(quest) && alone.getProgress(task) == 0,
                "Leaving moved, lost or doubled the submitted items: " + data.getProgress(task) + " and " + alone.getProgress(task));
        run(level, false, batch -> batch.remove(id));
        helper.succeed();
    }

    private interface Work { void run() throws Exception; }

    private static double millis(Work work) throws Exception {
        long started = System.nanoTime();
        work.run();
        return Math.round((System.nanoTime() - started) / 10_000.0) / 100.0;
    }

    /** 脚本处理一封信就很慢时，这一刻不再继续，其余的下一刻按原来的顺序送。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void slowDeliveriesContinueNextTick(GameTestHelper helper) {
        var owner = UUID.randomUUID();
        var queue = new com.creeperyang.contactquests.data.DeliveryQueue<String>(mail -> null, mail -> owner);
        for (String mail : List.of("slow", "second", "third")) queue.add(mail, 1);
        var arrived = new java.util.ArrayList<String>();
        kotlin.jvm.functions.Function1<com.creeperyang.contactquests.data.DeliveryQueue.Ticket<String>, Integer> deliver = ticket -> {
            arrived.add(ticket.getMail());
            long until = System.nanoTime() + 12_000_000L;
            while (ticket.getMail().equals("slow") && System.nanoTime() < until) Thread.onSpinWait();
            return null;
        };
        queue.tick(deliver);
        helper.assertTrue(arrived.equals(List.of("slow")), "First tick: " + arrived);
        for (int i = 0; i < 3; i++) queue.tick(deliver);
        helper.assertTrue(arrived.equals(List.of("slow", "second", "third")), "Later ticks: " + arrived);
        helper.succeed();
    }

    /** 上限放得很宽，只为发现“数量翻十倍、耗时翻百倍”这类问题；实际数字写在日志里。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void aThousandQuestsAndLettersStayFast(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().overworld();
        var player = player(level);
        UUID team = party(player).getId();
        String id = "cqtest:scale/" + team, npc = "CQScale_" + team;
        int amount = 1000;
        java.util.function.IntFunction<java.util.function.Consumer<com.creeperyang.contactquests.quest.QuestGraphBatch>> book = count -> batch -> {
            batch.chapter(id, Map.of("title", "Scale"));
            for (int i = 0; i < amount; i++) batch.quest(id, id + "/" + i, Map.of("title", "Job " + i, "x", i % 40, "y", i / 40,
                    "dependencies", i == 0 ? List.of() : List.of(id + "/" + (i - 1)),
                    "tasks", List.of(Map.of("type", "parcel", "npc", npc + "_" + i % 50, "item", "minecraft:coal", "count", count)),
                    "rewards", List.of(Map.of("type", "parcel", "npc", npc + "_" + i % 50, "item", "minecraft:emerald"))));
        };
        var limits = new LinkedHashMap<String, Double>();
        var times = new LinkedHashMap<String, Double>();
        try {
            limits.put("define 1000 quests", 15_000.0);
            times.put("define 1000 quests", millis(() -> apply(helper, book.apply(4))));
            limits.put("write and announce them", 15_000.0);
            times.put("write and announce them", millis(QuestGraphSync::flush));
            limits.put("run the same script again", 8_000.0);
            times.put("run the same script again", millis(() -> expect(helper, apply(helper, book.apply(4)), 0, 0, 0)));
            limits.put("change all 1000 tasks", 15_000.0);
            times.put("change all 1000 tasks", millis(() -> apply(helper, book.apply(5))));
            limits.put("change one quest", 2_000.0);
            times.put("change one quest", millis(() -> apply(helper, batch -> batch.quest(id, id + "/500", Map.of("subtitle", "Edited")))));
            limits.put("admin validate", 5_000.0);
            times.put("admin validate", millis(() -> QuestAudit.Companion.run(ServerQuestFile.INSTANCE)));

            var rewards = new RewardDeliverySavedData();
            for (int i = 0; i < amount; i++) rewards.addPendingReward(player.getUUID(), new ItemStack(Items.EMERALD), 100_000, npc, team);
            var tasks = new TaskDeliverySavedData();
            for (int i = 0; i < amount; i++) tasks.addParcel(player, quest(id + "/" + i).getTasks().iterator().next().id, 100_000, npc, 1, team);
            limits.put("100 ticks with 2000 letters on their way", 500.0);
            times.put("100 ticks with 2000 letters on their way", millis(() -> {
                for (int i = 0; i < 100; i++) { rewards.tick(level); tasks.tick(level); }
            }));
            limits.put("admin status", 2_000.0);
            times.put("admin status", millis(() -> new MailOverview(level.getServer(), null)));
            // 第二轮有脚本在听任务状态：普通进度变化不该让每封信都检查整本任务书。
            for (int round = 1; round <= 2; round++) {
                String step = "deliver 1000 letters" + (round == 1 ? "" : " while a script listens");
                var due = new TaskDeliverySavedData();
                for (int i = 0; i < amount; i++) due.addParcel(player, quest(id + "/" + i).getTasks().iterator().next().id, 1, npc, 1, team);
                limits.put(step, 10_000.0);
                var updates = new java.util.ArrayList<Double>();
                java.util.function.Consumer<com.creeperyang.contactquests.quest.QuestStateEvents.Change> script = change -> {};
                if (round == 2) com.creeperyang.contactquests.quest.QuestStateEvents.addListener(script);
                try {
                    times.put(step, millis(() -> {
                        for (int i = 0; i < 40; i++) updates.add(millis(() -> due.tick(level)));
                    }));
                } finally {
                    com.creeperyang.contactquests.quest.QuestStateEvents.removeListener(script);
                }
                com.creeperyang.contactquests.ContactQuests.info("CQ_DELIVERY_MS " + updates);
                // 128 封的数量上限确保前八次都有投递。容许一次类加载或 GC 暂停。
                helper.assertTrue(updates.stream().limit(8).filter(ms -> ms > 50).count() <= 1, "Repeated slow ticks, " + step + ": " + updates);
                int expected = round;
                long delivered = java.util.stream.IntStream.range(0, amount).filter(i -> progress(team).getProgress(quest(id + "/" + i).getTasks().iterator().next()) == expected).count();
                helper.assertTrue(delivered == amount, "Only " + delivered + " letters arrived, " + step);
            }
        } finally {
            run(level, false, batch -> batch.remove(id));
            QuestGraphSync.flush();
        }
        com.creeperyang.contactquests.ContactQuests.info("CQ_SCALE " + times);
        times.forEach((name, time) -> helper.assertTrue(time <= limits.get(name), name + " took " + time + " ms: " + times));
        helper.succeed();
    }
}
