package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.ContactQuests;
import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin;
import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData;
import com.creeperyang.contactquests.compat.kubejs.QuestOverrideSavedData;
import com.creeperyang.contactquests.data.*;
import com.creeperyang.contactquests.llm.NpcLlmSavedData;
import com.creeperyang.contactquests.llm.NpcLlmService;
import com.creeperyang.contactquests.quest.QuestStateEvents;
import com.creeperyang.contactquests.quest.reward.ParcelReward;
import com.creeperyang.contactquests.utils.ContactMailNbt;
import dev.ftb.mods.ftbquests.net.SyncQuestsMessage;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.FriendlyByteBuf;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.*;

/** 2.2.2 修复的崩溃、卡死与丢物品问题。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsReliabilityGameTests {
    private ContactQuestsReliabilityGameTests() {}

    /** 投递队列里属于该玩家与队伍、尚未送达的物品数量。 */
    static int pending(ServerLevel level, UUID player, UUID team, Item item) {
        int total = 0;
        for (Tag raw : RewardDeliverySavedData.Companion.get(level).save(new CompoundTag())
                .getList("PendingRewards", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            if (!entry.getUUID("uuid").equals(player) || !entry.hasUUID("team") || !entry.getUUID("team").equals(team)) continue;
            ItemStack mail = ItemStack.of(entry.getCompound("parcel"));
            if (mail.is(item)) total += mail.getCount();
            total += ContactMailNbt.INSTANCE.readContents(mail).stream()
                    .filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
        }
        return total;
    }

    @SuppressWarnings("unchecked")
    static Map<UUID, ServerPlayer> online(ServerLevel level) throws Exception {
        var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
        field.setAccessible(true);
        return (Map<UUID, ServerPlayer>) field.get(level.getServer().getPlayerList());
    }

    private static UUID teamOf(ServerPlayer player) {
        return FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow().getId();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void dynamicLogTextNeverInterruptsCallers(GameTestHelper helper) {
        ContactQuests.info("打 5% 折，%s，100%");
        ContactQuests.warn("%d items for %s", "not a number", "50% off");
        ContactQuests.error("missing argument %s %s", "one");
        ContactQuests.error("with a cause", new IllegalStateException("100% expected test failure"));
        ContactQuests.debug("trailing %", (Object[]) new Object[0]);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void damagedSavedRecordsDoNotDiscardOtherMail(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().overworld();
        ServerPlayer owner = player(level);

        var queue = new KubeJSMailQueueSavedData();
        for (int i = 1; i <= 3; i++) {
            queue.addMail(owner, "CQDamaged" + i, List.of(new ItemStack(Items.DIAMOND, i), new ItemStack(Items.APPLE)), 40, false, false);
        }
        queue = ContactQuestsTestUtil.roundTrip(queue, tag -> {
            var mails = tag.getList("PendingMails", Tag.TAG_COMPOUND);
            mails.getCompound(0).getList("Items", Tag.TAG_COMPOUND).getCompound(0).putString("id", "removed_mod:gone");
            mails.getCompound(1).remove("PlayerUUID");
        });
        var saved = queue.save(new CompoundTag()).getList("PendingMails", Tag.TAG_COMPOUND);
        helper.assertTrue(saved.size() == 2 && saved.getCompound(0).getString("Recipient").equals("CQDamaged1")
                && saved.getCompound(0).getList("Items", Tag.TAG_COMPOUND).size() == 1
                && saved.getCompound(1).getString("Recipient").equals("CQDamaged3")
                && saved.getCompound(1).getList("Items", Tag.TAG_COMPOUND).size() == 2,
                "A removed item or damaged record broke the other queued mail");

        var rewards = new RewardDeliverySavedData();
        for (int i = 1; i <= 2; i++) {
            rewards.addPendingReward(owner.getUUID(), new ItemStack(Items.EMERALD, i), 40, "CQDamaged", teamOf(owner));
        }
        rewards = ContactQuestsTestUtil.roundTrip(rewards,
                tag -> tag.getList("PendingRewards", Tag.TAG_COMPOUND).getCompound(0).remove("uuid"));
        helper.assertTrue(rewards.save(new CompoundTag()).getList("PendingRewards", Tag.TAG_COMPOUND).size() == 1,
                "One damaged reward discarded the whole delivery queue");

        var store = new NpcLlmSavedData();
        var c = store.conversation("CQDamagedNpc", teamOf(owner), owner.getUUID(), "player");
        c.getKeptItems().add(new ItemStack(Items.DIAMOND, 2));
        c.getKeptItems().add(new ItemStack(Items.GOLD_INGOT, 4));
        for (int i = 0; i < 2; i++) {
            c.getInbox().add(new NpcLlmSavedData.Mail(UUID.randomUUID(), owner.getUUID(), "letter " + i, List.of(new ItemStack(Items.APPLE))));
        }
        store = ContactQuestsTestUtil.roundTrip(store, tag -> {
            var conversation = tag.getList("Conversations", Tag.TAG_COMPOUND).getCompound(0);
            conversation.getList("kept_items", Tag.TAG_COMPOUND).getCompound(0).putString("id", "removed_mod:gone");
            conversation.getList("inbox", Tag.TAG_COMPOUND).getCompound(0).remove("player");
        });
        // 旧版会在这里因空物品抛出异常，导致之后每次自动保存都失败。
        store = ContactQuestsTestUtil.roundTrip(store);
        c = store.conversation("CQDamagedNpc", teamOf(owner), owner.getUUID(), "player");
        helper.assertTrue(c.getKeptItems().size() == 1 && c.getKeptItems().get(0).is(Items.GOLD_INGOT)
                && c.getInbox().size() == 1 && c.getInbox().get(0).getText().equals("letter 1"),
                "A removed item or damaged letter discarded the remaining AI NPC storage");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void disbandedTeamReleasesEveryHeldDelivery(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().overworld();
        ServerPlayer owner = player(level), member = player(level);
        var team = party(owner);
        join(team, owner, member);
        String npc = "CQDisband_" + team.getId();
        var quest = quest(level, "disband" + owner.getUUID());
        var task = task(level, quest, owner.getUUID().toString(), 8);

        var rewards = new RewardDeliverySavedData();
        rewards.addPendingReward(member.getUUID(), new ItemStack(Items.EMERALD, 3), 0, npc, team.getId());
        var tasks = new TaskDeliverySavedData();
        tasks.addParcel(member, task.id, 0, npc, 2, team.getId());
        var mail = new KubeJSMailQueueSavedData();
        // 原件 10 个，任务已消耗 6 个；只能退回剩余的 4 个。
        mail.addMail(member, npc, List.of(new ItemStack(Items.DIAMOND, 4)), 0, false, false, List.of(new ItemStack(Items.DIAMOND, 10)));
        var store = new NpcLlmSavedData();
        var shared = store.conversation(npc, team.getId(), owner.getUUID(), "team");
        shared.getKeptItems().add(new ItemStack(Items.COPPER_INGOT, 5));
        shared.setLastPlayer(owner.getUUID());
        shared.getInbox().add(new NpcLlmSavedData.Mail(UUID.randomUUID(), member.getUUID(), "waiting", List.of(new ItemStack(Items.IRON_INGOT, 2))));
        shared.getRewardItems().add(new NpcLlmSavedData.RewardEscrow(member.getUUID(), new ArrayList<>(List.of(new ItemStack(Items.GOLD_INGOT, 7)))));
        var personal = store.conversation(npc, team.getId(), member.getUUID(), "player");
        personal.getKeptItems().add(new ItemStack(Items.APPLE, 6));
        personal.getTurns().add(new NpcLlmSavedData.Turn("user", "remember me"));

        var online = online(level);
        try {
            NpcLlmService.INSTANCE.releaseDisbandedTeams(level, store);
            helper.assertTrue(store.all().size() == 2 && shared.getKeptItems().size() == 1, "An existing team lost its AI NPC storage");
            team.forceDisband(owner.createCommandSourceStack());
            UUID home = teamOf(member), ownerHome = teamOf(owner);
            helper.assertTrue(!home.equals(team.getId()) && FTBTeamsAPI.api().getManager().getTeamByID(team.getId()).isEmpty(),
                    "Fixture did not disband the team");

            rewards.tick(level);
            var redirected = rewards.save(new CompoundTag()).getList("PendingRewards", Tag.TAG_COMPOUND);
            helper.assertTrue(redirected.size() == 1 && redirected.getCompound(0).getUUID("team").equals(home),
                    "Reward stayed addressed to the disbanded team");

            tasks.tick(level);
            helper.assertTrue(tasks.save(new CompoundTag()).getList("PendingParcels", Tag.TAG_COMPOUND).isEmpty()
                    && MailHistorySavedData.Companion.get(level).recent(member.getUUID(), home).stream()
                    .anyMatch(r -> r.getState() == MailState.CANCELLED && r.getKind() == MailKind.TASK),
                    "Task delivery for a disbanded team was retried forever or vanished without a record");

            online.put(member.getUUID(), member);
            mail.tick(level);
            mail.tick(level);
            online.remove(member.getUUID());
            helper.assertTrue(mail.save(new CompoundTag()).getList("PendingMails", Tag.TAG_COMPOUND).isEmpty()
                    && pending(level, member.getUUID(), home, Items.DIAMOND) == 4,
                    "Undelivered NPC mail was kept, lost, or refunded items that a task had already consumed");

            NpcLlmService.INSTANCE.releaseDisbandedTeams(level, store);
            helper.assertTrue(pending(level, owner.getUUID(), ownerHome, Items.COPPER_INGOT) == 5
                    && pending(level, member.getUUID(), home, Items.IRON_INGOT) == 2
                    && pending(level, member.getUUID(), home, Items.GOLD_INGOT) == 7,
                    "Shared AI NPC storage was not returned to its senders");
            helper.assertTrue(store.all().size() == 1, "Shared conversation survived its team");
            var moved = store.all().get(0);
            helper.assertTrue(moved.getTeamId().equals(home) && moved.getKeptItems().get(0).getCount() == 6
                    && moved.getTurns().size() == 1 && store.conversation(npc, home, member.getUUID(), "player") == moved,
                    "Personal conversation did not follow the player");
            NpcLlmService.INSTANCE.releaseDisbandedTeams(level, store);
            helper.assertTrue(pending(level, member.getUUID(), home, Items.GOLD_INGOT) == 7, "Storage was returned twice");
        } finally {
            online.remove(member.getUUID());
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void joiningTeamCarriesTagsAndScriptStates(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = player(level), member = player(level);
        var ownerData = (ITeamDataExtension) (Object) ServerQuestFile.INSTANCE.getOrCreateTeamData(owner);
        var memberData = (ITeamDataExtension) (Object) ServerQuestFile.INSTANCE.getOrCreateTeamData(member);
        ownerData.contactQuests$unlockTag("cq_owner_tag");
        ownerData.contactQuests$forceQuest(101L);
        ownerData.contactQuests$blockQuest(102L);
        memberData.contactQuests$unlockTag("cq_member_tag");
        memberData.contactQuests$blockQuest(101L);
        memberData.contactQuests$forceQuest(102L);
        memberData.contactQuests$forceQuest(103L);
        var team = party(owner);
        var party = (ITeamDataExtension) (Object) ServerQuestFile.INSTANCE.getOrCreateTeamData(team);
        helper.assertTrue(party.contactQuests$hasTag("cq_owner_tag") && party.contactQuests$isQuestForced(101L)
                && party.contactQuests$isQuestBlocked(102L), "Creating a team dropped unlocked tags or script states");
        join(team, owner, member);
        helper.assertTrue(party.contactQuests$hasTag("cq_owner_tag") && party.contactQuests$hasTag("cq_member_tag")
                && party.contactQuests$isQuestForced(103L), "Joining a team dropped the member's tags or script states");
        helper.assertTrue(party.contactQuests$isQuestForced(101L) && !party.contactQuests$isQuestBlocked(101L)
                && party.contactQuests$isQuestBlocked(102L) && !party.contactQuests$isQuestForced(102L),
                "A joining member overrode the team's own script states");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void failedQuestSyncReleasesLock(GameTestHelper helper) throws Exception {
        quest(helper.getLevel(), "sync-lock");
        boolean failed = false;
        try { new SyncQuestsMessage(ServerQuestFile.INSTANCE).write(new FriendlyByteBuf(Unpooled.buffer(1, 4))); }
        catch (RuntimeException expected) { failed = true; }
        helper.assertTrue(failed, "Fixture did not interrupt the quest sync");
        // 旧版在这里会一直等待主线程没有释放的锁，单机游戏随之卡死。
        CompletableFuture.runAsync(() -> new SyncQuestsMessage(ServerQuestFile.INSTANCE).write(new FriendlyByteBuf(Unpooled.buffer())))
                .get(20, TimeUnit.SECONDS);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void interruptedProgressDoesNotSilenceStateEvents(GameTestHelper helper) {
        ServerPlayer owner = player(helper.getLevel());
        var data = ServerQuestFile.INSTANCE.getOrCreateTeamData(owner);
        var extension = (ITeamDataExtension) (Object) data;
        var changes = new ArrayList<String>();
        java.util.function.Consumer<QuestStateEvents.Change> listener = change -> {
            if (change.getTeamId().equals(data.getTeamId())) changes.add(change.getTag());
        };
        QuestStateEvents.addListener(listener);
        try {
            // 原生方法中途抛出异常时，只有开始、没有结束。
            QuestStateEvents.beginMutation(data, owner.getUUID(), owner, "native_complete");
            extension.contactQuests$unlockTag("cq_interrupted");
            helper.assertTrue(changes.isEmpty(), "Fixture transaction was not left open");
            QuestStateEvents.finishInterrupted();
            helper.assertTrue(changes.equals(List.of("cq_interrupted")), "The interrupted change was lost: " + changes);
            extension.contactQuests$unlockTag("cq_later");
            helper.assertTrue(changes.equals(List.of("cq_interrupted", "cq_later")), "Later changes stayed silent: " + changes);
        } finally {
            QuestStateEvents.removeListener(listener);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void teamMultiplierStaysPositiveAndBounded(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = player(level), member = player(level);
        join(party(owner), owner, member);
        var reward = new ParcelReward(ServerQuestFile.INSTANCE.newID(), quest(level, "multiplier" + owner.getUUID()));
        reward.setEnableTeamMultiplier(true);
        reward.setTeamRewardMultiplier(0.1f);
        helper.assertTrue(reward.calculateMultipliedCount(1, owner) == 1, "A small multiplier rounded the reward away");
        reward.setTeamRewardMultiplier(2.5f);
        helper.assertTrue(reward.calculateMultipliedCount(4, owner) == 20, "Normal multiplication changed");
        reward.setTeamRewardMultiplier(1000f);
        int large = reward.calculateMultipliedCount(1_500_000, owner);
        helper.assertTrue(large == 1_500_000, "Large multiplier overflowed: " + large);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void savedOverridesStayOutOfSharedQuestFile(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        var file = ServerQuestFile.INSTANCE;
        var quest = quest(level, "saved-override");
        var task = task(level, quest, "saved-override", 8);
        String target = task.getTargetAddressee();
        file.markDirty();
        file.saveNow();
        java.nio.file.Path path = null;
        try (var chapters = Files.list(file.getFolder().resolve("chapters"))) {
            for (var candidate : chapters.toList()) {
                if (Files.readString(candidate).contains(task.getCodeString())) path = candidate;
            }
        }
        helper.assertTrue(path != null && Files.readString(path).contains("count: 8L"), "Fixture is not in the shared quest file");

        helper.assertTrue(ContactKubeJSPlugin.editParcelTaskSaved(level, task.getCodeString(), new ItemStack(Items.EMERALD), 5, target + "_world")
                && ContactKubeJSPlugin.editParcelTaskSaved(level, task.getCodeString(), null, 6, null), "Fixture override was rejected");
        file.markDirty();
        file.saveNow();
        String shared = Files.readString(path);
        helper.assertTrue(shared.contains("count: 8L") && !shared.contains("count: 6L") && !shared.contains("count: 5L")
                && !shared.contains(target + "_world") && !shared.contains("minecraft:emerald"),
                "A per-world override leaked into the quest file shared by every world");
        helper.assertTrue(task.getCount() == 6 && task.getItemStack().is(Items.EMERALD)
                && task.getTargetAddressee().equals(target + "_world"), "Saving discarded the running world's override");

        // 覆写之后又做了全局修改：以全局修改为准，其余覆写不受影响。
        ContactKubeJSPlugin.editParcelTask(task.getCodeString(), null, 9, null);
        file.markDirty();
        file.saveNow();
        shared = Files.readString(path);
        var remaining = QuestOverrideSavedData.Companion.get(level).getOverride(task.id);
        helper.assertTrue(shared.contains("count: 9L") && !shared.contains(target + "_world") && task.getCount() == 9
                && remaining != null && !remaining.contains("count") && remaining.contains("target") && remaining.contains("item"),
                "A later global edit was lost or cleared unrelated overrides");
        QuestOverrideSavedData.Companion.get(level).clearOverride(task.id, null);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void stoppingServerPersistsBufferedRewards(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().overworld();
        ServerPlayer owner = player(level);
        var queue = RewardDeliverySavedData.Companion.get(level);
        RewardDistributionManager.INSTANCE.flush(level);
        queue.setDirty(false);
        RewardDistributionManager.INSTANCE.distribute(owner, new ItemStack(Items.NETHERITE_INGOT, 3), "CQStopping", false);
        helper.assertTrue(queue.isDirty(), "Fixture reward bypassed the buffer");
        ContactQuests.INSTANCE.onServerStopping(new ServerStoppingEvent(level.getServer()));
        queue.setDirty(false);
        helper.assertTrue(!queue.isDirty(), "A reward is still unsent after the server stopped");
        helper.assertTrue(pending(level, owner.getUUID(), teamOf(owner), Items.NETHERITE_INGOT) == 3,
                "Rewards granted just before shutdown were not written to the delivery queue");
        RewardDistributionManager.INSTANCE.flush(level);
        helper.assertTrue(pending(level, owner.getUUID(), teamOf(owner), Items.NETHERITE_INGOT) == 3, "Buffered reward was queued twice");
        helper.succeed();
    }
}
