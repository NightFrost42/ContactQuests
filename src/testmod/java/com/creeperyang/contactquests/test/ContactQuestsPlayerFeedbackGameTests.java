package com.creeperyang.contactquests.test;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.bind;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.mailbox;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.party;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.quest;
import static com.creeperyang.contactquests.test.ContactQuestsLlmSettingsGameTests.listener;

import com.creeperyang.contactquests.client.util.FillSlots;
import com.creeperyang.contactquests.config.ChoiceTemplateConfig;
import com.creeperyang.contactquests.item.TeamBinderRequests;
import com.creeperyang.contactquests.mailbox.TeamMailHelper;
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

import java.util.Collections;
import java.util.List;
import java.util.Map;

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
    public static void bulkDeliveriesAnnounceOncePerTick(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = listener(level);
        var team = party(player);
        helper.assertTrue(bind(player, mailbox(helper, 1)) == InteractionResult.SUCCESS, "Fixture mailbox was not bound");
        var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") var online = (List<net.minecraft.server.level.ServerPlayer>) field.get(level.getServer().getPlayerList());
        online.add(player);
        try {
            player.messages.clear();
            for (int i = 0; i < 5; i++) {
                helper.assertTrue(TeamMailHelper.INSTANCE.sendParcelToTeam(level, team.getId(), new ItemStack(Items.PAPER, i + 1)) == null,
                        "Mailbox refused parcel " + i);
            }
            helper.assertTrue(Collections.frequency(player.messages, "contactquests.message.parcel_received") == 1,
                    "Parcels delivered in the same tick were announced separately: " + player.messages);
        } finally {
            online.remove(player);
            ContactQuestsExtendedGameTests.cleanupMailbox(team.getId());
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
