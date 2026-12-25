package com.creeperyang.contactquests.test;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.player;

import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData;
import com.creeperyang.contactquests.data.ChoiceRewardSavedData;
import com.creeperyang.contactquests.data.ContactBook;
import com.creeperyang.contactquests.data.MailHistorySavedData;
import com.creeperyang.contactquests.data.MailKind;
import com.creeperyang.contactquests.data.MailRecord;
import com.creeperyang.contactquests.data.MailState;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.llm.NpcLlmConfig;
import com.creeperyang.contactquests.llm.NpcLlmSavedData;
import com.creeperyang.contactquests.network.MailPageMessage;
import com.creeperyang.contactquests.network.RequestMailPage;
import com.creeperyang.contactquests.order.OrderMarks;
import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.QuestKeys;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 通讯录只列玩家认识的人，数量与在途邮件都对得上。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsContactBookGameTests {
    private ContactQuestsContactBookGameTests() {}

    private static Map<String, Object> mail(String key, String type, String npc, Object... values) {
        var map = new LinkedHashMap<String, Object>(Map.of("key", key, "type", type, "npc", npc));
        for (int i = 0; i < values.length; i += 2) map.put((String) values[i], values[i + 1]);
        return map;
    }

    /** 会长、同学、先来现在就能寄；后到、未解锁、秘密、幽灵、寄奖励和旅商要满足各自的条件才会认识。 */
    static void define(QuestGraphBatch batch, String root, String id, String tag) {
        batch.chapter(root, Map.of("title", "Contacts"));
        batch.quest(root, root + "/open", Map.of("tasks", List.of(
                        mail(root + "/iron", "parcel", "会长" + id, "item", "minecraft:iron_ingot", "count", 64),
                        mail(root + "/gold", "red_packet", "会长" + id, "item", "minecraft:gold_ingot", "count", 8)),
                "rewards", List.of(
                        mail(root + "/sealed", "parcel", "寄奖励" + id, "item", "minecraft:diamond", "count", 1, "hideContents", true),
                        mail(root + "/choice", "parcel_choice", "旅商" + id, "tableData",
                                Map.of("rewards", List.of(Map.of("item", "minecraft:diamond", "count", 1)))))));
        batch.quest(root, root + "/classmate", Map.of("tasks", List.of(
                mail(root + "/card", "postcard", "同学" + id, "text", "hello"))));
        batch.quest(root, root + "/ordered", Map.of("requireSequentialTasks", true, "tasks", List.of(
                mail(root + "/first", "parcel", "先来" + id, "item", "minecraft:coal", "count", 2),
                mail(root + "/second", "parcel", "后到" + id, "item", "minecraft:coal", "count", 2))));
        batch.quest(root, root + "/later", Map.of("dependencies", List.of(root + "/open"), "tasks", List.of(
                mail(root + "/later_task", "parcel", "未解锁" + id, "item", "minecraft:coal", "count", 2))));
        batch.quest(root, root + "/secret", Map.of("requiredTags", List.of(tag), "hideWithoutTags", true, "tasks", List.of(
                mail(root + "/secret_task", "parcel", "秘密" + id, "item", "minecraft:coal", "count", 2))));
        batch.chapter(root + "/hidden", Map.of("title", "Hidden", "alwaysInvisible", true));
        batch.quest(root + "/hidden", root + "/ghost", Map.of("tasks", List.of(
                mail(root + "/ghost_task", "parcel", "幽灵" + id, "item", "minecraft:coal", "count", 2))));
    }

    static void remove(QuestGraphBatch batch, String root) {
        batch.remove(root);
        batch.remove(root + "/hidden");
    }

    /** 其他测试也往同一份任务里加东西，只看名字以 [id] 结尾的人。 */
    private static Map<String, ContactBook.Contact> list(ServerPlayer player, String id, Map<Long, Long> pending, List<MailRecord> met) {
        var file = ServerQuestFile.INSTANCE;
        var map = new LinkedHashMap<String, ContactBook.Contact>();
        ContactBook.INSTANCE.list(file, file.getOrCreateTeamData(player), player.getUUID(), met, task -> pending.getOrDefault(task.id, 0L))
                .stream().filter(contact -> contact.getName().endsWith(id)).forEach(contact -> map.put(contact.getName().replace(id, ""), contact));
        return map;
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void contactBookListsOnlyPeopleYouKnow(GameTestHelper helper) {
        var level = helper.getLevel().getServer().overworld();
        var player = player(level);
        var id = player.getUUID().toString().replace("-", "");
        String root = "cqtest:contacts/" + id, tag = "CQContactTag" + id;
        var created = QuestGraphBatch.Companion.run(level, false, batch -> {
            define(batch, root, id, tag);
            batch.quest(root, root + "/expired", Map.of("requiredTags", List.of(OrderMarks.CLOSED), "tagMode", "ALL", "hideWithoutTags", true, "tasks", List.of(
                    mail(root + "/expired_task", "parcel", "已截止" + id, "item", "minecraft:coal", "count", 4))));
            return kotlin.Unit.INSTANCE;
        });
        try {
            helper.assertTrue(created.getOk(), created.toString());
            var file = ServerQuestFile.INSTANCE;
            var data = file.getOrCreateTeamData(player);
            var iron = file.getTask(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, root + "/iron"));
            var gold = file.getTask(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, root + "/gold"));
            var card = file.getTask(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, root + "/card"));
            data.setProgress(iron, 10);

            var known = list(player, id, Map.of(iron.id, 14L, card.id, 1L), List.of());
            helper.assertTrue(known.keySet().equals(Set.of("会长", "同学", "先来")),
                    "People who are still locked, hidden or only named by a reward were listed: " + known.keySet());
            var chief = known.get("会长");
            helper.assertTrue(chief.getMissing() == 2 && chief.getWants().get(0).getTask() == iron && chief.getWants().get(0).getRemaining() == 40
                    && chief.getWants().get(1).getRemaining() == 8 && chief.getOnTheWay() == 0 && !chief.getChatty(), "Wrong amounts for the guild master");
            // 有的人来往过，有的人还没有，按最近来往排在一起。
            var recent = list(player, id, Map.of(iron.id, 14L, card.id, 1L), List.of(new MailRecord(MailKind.TASK, MailState.DELIVERED, "先来" + id, 0, 0, 500, "")));
            helper.assertTrue(List.copyOf(recent.keySet()).equals(List.of("先来", "会长", "同学")), "The latest contact should come first: " + recent.keySet());
            var classmate = known.get("同学");
            helper.assertTrue(classmate.getMissing() == 0 && classmate.getWants().size() == 1 && classmate.getWants().get(0).getRemaining() == 0,
                    "A postcard that is already on its way is still asked for");
            helper.assertTrue(List.copyOf(known.keySet()).get(2).equals("同学"), "People who still wait for something come first: " + known.keySet());

            // 做完任务后，新的任务解锁、自选奖励等着明信片；普通奖励没有领取之前不透露是谁寄来的。
            data.setProgress(iron, 64);
            data.setProgress(gold, 8);
            Quest open = iron.getQuest();
            helper.assertTrue(data.isCompleted(open), "The fixture quest is not completed");
            known = list(player, id, Map.of(), List.of());
            helper.assertTrue(known.containsKey("会长") && known.get("会长").getWants().isEmpty() && known.containsKey("未解锁")
                    && known.containsKey("旅商") && known.get("旅商").getChoices().size() == 1 && known.get("旅商").getMissing() == 1
                    && !known.containsKey("寄奖励"), "Wrong people after finishing the quest: " + known.keySet());
            var full = list(player, id, Map.of(), List.of(new MailRecord(MailKind.TASK, MailState.FULL, "旅商" + id, 1, 0, 0, "")));
            helper.assertTrue(full.get("旅商").getMissing() == 1, "Other mail on the way hides a reward that still needs a postcard");
            var sent = list(player, id, Map.of(), List.of(new MailRecord(MailKind.TASK, MailState.FULL, "旅商" + id, 2, 1, 0, "")));
            helper.assertTrue(sent.get("旅商").getMissing() == 0 && sent.get("旅商").getOnTheWay() == 2, "A mailed reward postcard is still asked for");
            // 轮换订单截止后，在途的邮件照样算数，但不再请玩家继续寄。
            var expired = file.getTask(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, root + "/expired_task"));
            ((ITeamDataExtension) data).contactQuests$forceQuest(expired.getQuest().id);
            helper.assertTrue(data.canStartTasks(expired.getQuest()), "The closed order does not accept mail that is on its way");
            var late = list(player, id, Map.of(expired.id, 2L), List.of(new MailRecord(MailKind.TASK, MailState.TRANSIT, "已截止" + id, 1, 0, 0, "")));
            helper.assertTrue(late.containsKey("已截止") && late.get("已截止").getMissing() == 0 && late.get("已截止").getWants().isEmpty()
                    && late.get("已截止").getOnTheWay() == 1, "A closed order still asks for mail");
            data.markRewardAsClaimed(player.getUUID(), file.getReward(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.REWARD, root + "/sealed")), 1);
            ((ITeamDataExtension) data).contactQuests$unlockTag(tag);
            known = list(player, id, Map.of(), List.of());
            helper.assertTrue(known.containsKey("寄奖励") && known.get("寄奖励").getWants().isEmpty() && known.containsKey("秘密")
                    && !known.containsKey("后到") && !known.containsKey("幽灵"), "Wrong people after claiming and unlocking: " + known.keySet());
        } finally {
            QuestGraphBatch.Companion.run(level, false, batch -> {
                remove(batch, root);
                return kotlin.Unit.INSTANCE;
            });
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void contactBookCountsMailOnTheWay(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var player = player(level);
        var stranger = player(level);
        var id = player.getUUID().toString().substring(0, 8);
        String friend = "老友" + id, past = "旧识" + id, talker = "健谈" + id, unmet = "未见" + id;
        UUID team = FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow().getId();
        UUID strangerTeam = FTBTeamsAPI.api().getManager().getTeamForPlayerID(stranger.getUUID()).orElseThrow().getId();
        var original = NpcLlmConfig.INSTANCE.current();
        var talks = NpcLlmSavedData.Companion.get(level);
        var choice = new ChoiceRewardSavedData.Request(UUID.randomUUID(), player.getUUID(), team, 1, 0, 0, "", friend, "", "", true, 5000, false,
                ItemStack.EMPTY, false, false);
        try {
            var npcs = new LinkedHashMap<>(original.getNpcs());
            npcs.put(talker, ContactQuestsExtendedGameTests.mockNpc(false));
            npcs.put(unmet, ContactQuestsExtendedGameTests.mockNpc(true));
            var providers = new LinkedHashMap<>(original.getProviders());
            providers.putIfAbsent("mock", new NpcLlmConfig.Provider());
            NpcLlmConfig.INSTANCE.configure(new NpcLlmConfig.Config(true, providers, npcs));
            helper.assertTrue(ContactBook.INSTANCE.met(player).isEmpty(), "A new player already knows someone: " + ContactBook.INSTANCE.met(player));

            var rewards = RewardDeliverySavedData.Companion.get(level);
            rewards.addPendingReward(player.getUUID(), new ItemStack(Items.APPLE), 5000, friend, team);
            rewards.addPendingReward(player.getUUID(), new ItemStack(Items.APPLE), 5000, friend, team);
            rewards.addPendingReward(stranger.getUUID(), new ItemStack(Items.APPLE), 5000, "别人的" + id, strangerTeam);
            KubeJSMailQueueSavedData.Companion.get(level).addMail(player, friend, List.of(new ItemStack(Items.PAPER)), 5000, false, false);
            ContactQuestsAdminGameTests.inFlight(level).put(choice.getToken(), choice);
            var history = MailHistorySavedData.Companion.get(level);
            history.record(player.getUUID(), team, new MailRecord(MailKind.TASK, MailState.DELIVERED, past, 5, 0, 100, "item.minecraft.diamond"));
            history.record(player.getUUID(), team, new MailRecord(MailKind.REWARD, MailState.DELIVERED, past, 1, 0, 300, ""));
            history.record(player.getUUID(), team, new MailRecord(MailKind.REWARD, MailState.DELIVERED, friend, 1, 0, 200, ""));
            talks.conversation(talker, team, player.getUUID(), "player").getTurns().add(new NpcLlmSavedData.Turn("user", "hello"));

            var page = new RequestMailPage(true, RequestMailPage.CONTACTS).snapshot(player);
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            MailPageMessage.Companion.getSTREAM_CODEC().encode(buffer, page);
            var received = MailPageMessage.Companion.getSTREAM_CODEC().decode(buffer);
            var rows = new LinkedHashMap<String, MailRecord>();
            received.getRecords().forEach(row -> rows.put(row.getPeer(), row));
            helper.assertTrue(received.getPage() == RequestMailPage.CONTACTS && rows.keySet().equals(Set.of(friend, past, talker)),
                    "Someone else's mail or an unmet character was listed, or a row was lost: " + rows);
            helper.assertTrue(rows.get(friend).getAmount() == 4 && rows.get(friend).getTicks() == 1 && rows.get(friend).getState() == MailState.TRANSIT
                            && rows.get(friend).getTime() == 200,
                    "Wrong mail on the way: " + rows.get(friend));
            helper.assertTrue(rows.get(past).getAmount() == 0 && rows.get(past).getTime() == 300 && rows.get(past).getItem().isEmpty()
                    && rows.get(talker).getKind() == MailKind.NPC && rows.get(past).getKind() == MailKind.TASK, "Wrong summary: " + rows);

            var contacts = list(player, id, Map.of(), received.getRecords());
            helper.assertTrue(List.copyOf(contacts.keySet()).equals(List.of("老友", "旧识", "健谈")) && contacts.get("老友").getOnTheWay() == 4
                    && contacts.get("健谈").getChatty() && !contacts.get("旧识").getChatty(), "Wrong contacts: " + contacts.keySet());
            helper.assertTrue(new RequestMailPage(true, 0).snapshot(player).getRecords().size() == 3 && new RequestMailPage(false, 0).snapshot(player).getTotal() == 4,
                    "The ordinary pages changed");
        } finally {
            NpcLlmConfig.INSTANCE.configure(original);
            talks.remove(talks.conversation(talker, team, player.getUUID(), "player"));
            ContactQuestsAdminGameTests.inFlight(level).remove(choice.getToken());
        }
        helper.succeed();
    }
}
