package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.bind;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.mailbox;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.party;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.quest;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.task;
import static com.creeperyang.contactquests.test.ContactQuestsLlmSettingsGameTests.listener;

import com.creeperyang.contactquests.client.util.FillSlots;
import com.creeperyang.contactquests.config.ChoiceTemplateConfig;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.item.TeamBinderRequests;
import com.creeperyang.contactquests.llm.NpcLlmConfig;
import com.creeperyang.contactquests.llm.NpcLlmSavedData;
import com.creeperyang.contactquests.llm.NpcLlmService;
import com.creeperyang.contactquests.mailbox.MailArrivals;
import com.creeperyang.contactquests.mailbox.TeamMailHelper;
import com.creeperyang.contactquests.quest.QuestGraphService;
import com.creeperyang.contactquests.quest.TagNames;
import com.creeperyang.contactquests.quest.task.RedPacketTask;
import com.creeperyang.contactquests.registry.ModItems;
import com.creeperyang.contactquests.utils.RedPacketUtils;
import com.flechazo.contact.common.screenhandler.RedPacketEnvelopeScreenHandler;
import com.flechazo.contact.common.screenhandler.WrappingPaperScreenHandler;
import com.flechazo.contact.platform.PlatformHelper;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.contents.TranslatableContents;

/** 玩家直接能感觉到的规则：填充数量、绑定卡限领、提示合并与祝福语。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsPlayerFeedbackGameTests {
    private ContactQuestsPlayerFeedbackGameTests() {}

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void fillAmountsFollowRealStackLimits(GameTestHelper helper) {
        var player = listener(helper.getLevel().getServer().overworld());
        var envelope = new RedPacketEnvelopeScreenHandler(91, player.getInventory()).getSlot(0);
        ItemStack pearls = new ItemStack(Items.ENDER_PEARL, 16);
        ItemStack large = new ItemStack(Items.DIAMOND, 64);
        large.set(DataComponents.MAX_STACK_SIZE, 99);
        helper.assertTrue(FillSlots.amount(envelope, pearls, 40) == 16 && FillSlots.amount(envelope, pearls, 5) == 5
                        && FillSlots.amount(envelope, new ItemStack(Items.IRON_SWORD), 3) == 1
                        && FillSlots.amount(envelope, new ItemStack(Items.DIAMOND, 64), 200) == 64
                        && FillSlots.amount(envelope, large, 200) == 99 && FillSlots.amount(envelope, pearls, -3) == 0,
                "An empty envelope did not follow the item's own stack limit");

        envelope.set(pearls.copyWithCount(10));
        ItemStack named = pearls.copy();
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Named"));
        helper.assertTrue(FillSlots.room(envelope, pearls) == 6 && FillSlots.room(envelope, named) == 0
                        && FillSlots.room(envelope, new ItemStack(Items.DIAMOND)) == 0 && FillSlots.room(envelope, ItemStack.EMPTY) == 0,
                "Items that cannot merge were treated as placeable");
        envelope.set(pearls.copy());
        helper.assertTrue(FillSlots.room(envelope, pearls) == 0, "A full envelope still reported room");

        SimpleContainer inner = new SimpleContainer(1);
        inner.setItem(0, new ItemStack(Items.DIAMOND));
        var paper = new WrappingPaperScreenHandler(92, player.getInventory(), false).getSlot(0);
        helper.assertTrue(FillSlots.room(paper, RedPacketUtils.INSTANCE.getRedPacket(inner, "nested", "CQ")) == 0,
                "A packed letter was offered to a slot that rejects it");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void bindingCardsAreLimitedAndKeptInCreative(GameTestHelper helper) throws Exception {
        var player = listener(helper.getLevel().getServer().overworld());
        var card = ModItems.INSTANCE.getTEAM_BINDING_CARD().get();
        player.getInventory().clearContent();
        helper.assertTrue(TeamBinderRequests.request(player) && player.getInventory().countItem(card) == 1, "The first card was refused");
        helper.assertTrue(!TeamBinderRequests.request(player) && player.getInventory().countItem(card) == 1
                && player.messages.contains("contactquests.binder.already_owned"), "A second card was given to a player who has one");
        player.getInventory().clearContent();
        helper.assertTrue(!TeamBinderRequests.request(player) && player.getInventory().countItem(card) == 0
                && player.messages.contains("contactquests.binder.cooldown"), "Cards could be taken repeatedly without waiting");

        var team = party(player);
        var upper = mailbox(helper, 1);
        player.getAbilities().instabuild = true;
        try {
            helper.assertTrue(bind(player, upper) == InteractionResult.SUCCESS && team.getId().equals(
                            PlatformHelper.getMailboxOwner(helper.getLevel().dimension(), upper)) && player.getMainHandItem().getCount() == 1,
                    "Creative binding failed or used up the card");
        } finally {
            player.getAbilities().instabuild = false;
            ContactQuestsExtendedGameTests.cleanupMailbox(team.getId());
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void bulkDeliveriesAnnounceOnce(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = listener(level);
        var team = party(player);
        helper.assertTrue(bind(player, mailbox(helper, 1)) == InteractionResult.SUCCESS, "Fixture mailbox was not bound");
        var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") var online = (List<net.minecraft.server.level.ServerPlayer>) field.get(level.getServer().getPlayerList());
        online.add(player);
        var server = level.getServer();
        int now = server.getTickCount();
        try {
            player.messages.clear();
            for (int i = 0; i < 6; i++) {
                helper.assertTrue(TeamMailHelper.INSTANCE.sendParcelToTeam(level, team.getId(), new ItemStack(Items.PAPER, i + 1),
                        i < 4 ? "会长" : i == 4 ? "老猎人" : " ") == null, "Mailbox refused parcel " + i);
            }
            MailArrivals.INSTANCE.tick(server, now + 1);
            helper.assertTrue(player.messages.isEmpty(), "The first parcel was announced before the rest could arrive");
            MailArrivals.INSTANCE.tick(server, now + 10);
            String text = String.join("|", player.texts);
            helper.assertTrue(player.messages.equals(List.of(MailArrivals.ARRIVED_MANY)) && text.contains("会长") && text.contains("老猎人")
                    && text.contains("6"), "Six parcels should be announced once, with every sender: " + player.texts);

            // 清理满箱时后续邮件会一封接一封补进来，不能每封都提示。
            player.messages.clear();
            player.texts.clear();
            TeamMailHelper.INSTANCE.sendParcelToTeam(level, team.getId(), new ItemStack(Items.PAPER), "铁匠");
            MailArrivals.INSTANCE.tick(server, now + 60);
            helper.assertTrue(player.messages.isEmpty(), "Follow-up mail was announced again right away");
            for (var sender : List.of("甲", "乙", "丙", "丁")) MailArrivals.INSTANCE.add(server, team.getId(), sender);
            MailArrivals.INSTANCE.tick(server, now + 110);
            text = String.join("|", player.texts);
            helper.assertTrue(player.messages.equals(List.of(MailArrivals.ARRIVED_MANY)) && text.contains("5")
                    && text.contains("乙") && !text.contains("丁"), "Follow-up mail was not summed up: " + player.texts);

            player.messages.clear();
            player.texts.clear();
            MailArrivals.INSTANCE.clear();
            MailArrivals.INSTANCE.add(server, team.getId(), "会长");
            MailArrivals.INSTANCE.tick(server, now + 500);
            helper.assertTrue(player.messages.equals(List.of(MailArrivals.ARRIVED)) && String.join("|", player.texts).contains("会长"),
                    "A single parcel did not name its sender: " + player.texts);
        } finally {
            online.remove(player);
            ContactQuestsExtendedGameTests.cleanupMailbox(team.getId());
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void loginRemindsAboutWaitingMail(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = listener(level);
        var team = party(player);
        try {
            MailArrivals.INSTANCE.remind(player);
            helper.assertTrue(player.messages.isEmpty(), "A player without mail was reminded: " + player.texts);

            var waiting = RewardDeliverySavedData.Companion.get(level);
            waiting.addPendingReward(player.getUUID(), new ItemStack(Items.PAPER), 0, "会长", team.getId());
            waiting.tick(level);
            waiting.tick(level);
            player.messages.clear();
            MailArrivals.INSTANCE.remind(player);
            helper.assertTrue(player.messages.equals(List.of("contactquests.mail.notice.unbound")),
                    "Mail held back by a missing mailbox was not mentioned: " + player.messages);

            helper.assertTrue(bind(player, mailbox(helper, 1)) == InteractionResult.SUCCESS, "Fixture mailbox was not bound");
            for (int i = 0; i < 3; i++) TeamMailHelper.INSTANCE.sendParcelToTeam(level, team.getId(), new ItemStack(Items.PAPER), "会长");
            player.messages.clear();
            player.texts.clear();
            MailArrivals.INSTANCE.remind(player);
            helper.assertTrue(player.messages.equals(List.of(MailArrivals.WAITING)) && String.join("|", player.texts).contains("3"),
                    "Mail in the mailbox was not mentioned once: " + player.texts);
        } finally {
            MailArrivals.INSTANCE.clear();
            ContactQuestsExtendedGameTests.cleanupMailbox(team.getId());
        }
        helper.succeed();
    }

    /** 玩家看不到内部标签名；起过名的、本身是一句话的照常显示；编辑模式下附上原名。 */
    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void internalTagNamesStayHidden(GameTestHelper helper) {
        for (String internal : List.of("CQUiUnlockB", "guild_member", "commission/6f1c2d3e-1111-2222-3333-444455556666", "线索/6f1c2d3e", "a b 6f1c2d3e4a")) {
            helper.assertTrue(TagNames.of(internal) == null && !TagNames.INSTANCE.discovered(List.of(internal), false).getString().contains(internal)
                            && !TagNames.missing(List.of(internal), false, false).getString().contains(internal)
                            && TagNames.INSTANCE.discovered(List.of(internal), true).getString().contains(internal),
                    "Internal tag was shown to players, or hidden from authors: " + internal);
        }
        for (String readable : List.of("协会正式成员", "Guild member", "旧地图 1")) {
            helper.assertTrue(TagNames.of(readable).getString().equals(readable)
                    && TagNames.INSTANCE.discovered(List.of("x_1", readable), false).getString().contains(readable), "Readable tag was hidden: " + readable);
        }
        // 测试模组的语言文件给这个标签起了名字。
        var named = TagNames.of("cqtest_named");
        helper.assertTrue(named != null && named.getString().equals("Old map")
                        && TagNames.missing(List.of("cqtest_named", "协会正式成员"), true, false).getString().contains("Old map")
                        && TagNames.INSTANCE.discovered(List.of("cqtest_named"), true).getString().contains("Old map [cqtest_named]"),
                "A tag named by the language file was not used");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void lockReasonsDoNotLeakNames(GameTestHelper helper) {
        var level = helper.getLevel().getServer().overworld();
        var player = listener(level);
        String key = "reasons" + player.getUUID();
        var quest = quest(level, key);
        var chosen = quest(level, key + "a");
        var untouched = quest(level, key + "b");
        QuestGraphService.INSTANCE.updateQuest(level, chosen.getCodeString(), Map.of("title", "Chosen road"));
        QuestGraphService.INSTANCE.updateQuest(level, untouched.getCodeString(), Map.of("title", "Secret road"));
        var task = task(level, chosen, key, 1);
        var data = ServerQuestFile.INSTANCE.getOrCreateTeamData(player);
        QuestGraphService.INSTANCE.updateQuest(level, quest.getCodeString(), Map.of("requiredTags", List.of("cq_internal", "协会正式成员"),
                "mutex", List.of(chosen.getCodeString(), untouched.getCodeString()), "mutexMode", "ANY"));
        var reason = data.getCannotStartReason(quest);
        helper.assertTrue(key(reason).equals("contactquests.quest.locked.missing_tags") && reason.getString().contains("协会正式成员")
                && !reason.getString().contains("cq_internal"), "Missing tags were not explained in player words: " + reason.getString());
        ((ITeamDataExtension) data).contactQuests$unlockTag("协会正式成员");
        helper.assertTrue(key(data.getCannotStartReason(quest)).equals("contactquests.quest.locked.missing_clue"), "An unnamed tag was not described as a clue");
        data.setProgress(task, 1);
        reason = data.getCannotStartReason(quest);
        helper.assertTrue(key(reason).equals("contactquests.quest.locked.mutex_tasks") && reason.getString().contains("Chosen road")
                && !reason.getString().contains("Secret road"), "The other path was not explained by what the team did: " + reason.getString());
        helper.succeed();
    }

    private static String key(Component message) {
        return message.getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void aiNpcConfirmsTheFirstLetter(GameTestHelper helper) {
        var level = helper.getLevel().getServer().overworld();
        var player = listener(level);
        var original = NpcLlmConfig.INSTANCE.current();
        String name = "CQAck_" + player.getUUID().toString().substring(0, 8);
        var npc = new NpcLlmConfig.Npc(true, "mock", "persona", "player", 12, "", "", List.of(), "", "test", 0, 12000);
        var team = dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow().getId();
        var talk = NpcLlmSavedData.Companion.get(level).conversation(name, team, player.getUUID(), "player");
        talk.setLastTick(level.getGameTime());
        try {
            NpcLlmConfig.INSTANCE.configure(new NpcLlmConfig.Config(true, Map.of("mock", new NpcLlmConfig.Provider()), Map.of(name, npc)));
            for (int i = 0; i < 3; i++) NpcLlmService.INSTANCE.receive(player, name, List.of(new ItemStack(Items.PAPER)));
            helper.assertTrue(player.messages.equals(List.of("contactquests.llm.received")) && String.join("|", player.texts).contains(name),
                    "Only the first unanswered letter should be confirmed: " + player.texts);
            talk.getInbox().clear();
            talk.setFailures(2);
            NpcLlmService.INSTANCE.receive(player, name, List.of(new ItemStack(Items.PAPER)));
            helper.assertTrue(player.messages.size() == 1, "A letter was confirmed although the NPC cannot be reached");
        } finally {
            talk.getInbox().clear();
            NpcLlmConfig.INSTANCE.configure(original);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void typedLineBreaksAndLongLettersStillWork(GameTestHelper helper) {
        var level = helper.getLevel().getServer().overworld();
        var task = new RedPacketTask(ServerQuestFile.INSTANCE.newID(), quest(level, "blessing" + java.util.UUID.randomUUID()));
        task.setItemStack(new ItemStack(Items.GOLD_INGOT));
        task.setBlessing("Happy\\nYear");
        SimpleContainer inner = new SimpleContainer(1);
        inner.setItem(0, new ItemStack(Items.GOLD_INGOT));
        for (String text : List.of("Happy\nYear", "Happy\\nYear", "  Happy\\nYear ")) {
            helper.assertTrue(task.test(RedPacketUtils.INSTANCE.getRedPacket(inner, text, "CQ")), "Blessing was rejected: " + text);
        }
        helper.assertTrue(!task.test(RedPacketUtils.INSTANCE.getRedPacket(inner, "Happy Year", "CQ")), "A different blessing was accepted");

        var template = new ChoiceTemplateConfig.Template("long", 1, "{quest}|{reward}");
        String longText = ChoiceTemplateConfig.INSTANCE.fill(template, Map.of("quest", "长".repeat(1021), "reward", "😀😀"));
        helper.assertTrue(longText.length() == 1022 && longText.endsWith("|"), "Long letters were not cut at the card limit: " + longText.length());
        helper.assertTrue(ChoiceTemplateConfig.INSTANCE.fill(template, Map.of("quest", "Q", "reward", "100%")).equals("Q|100%"),
                "A normal letter was changed");
        helper.succeed();
    }
}
