package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.compat.OptionalMixinPlugin;
import com.creeperyang.contactquests.compat.contact.ContactCompat;
import com.creeperyang.contactquests.compat.contact.ContactCompat.Feature;
import com.creeperyang.contactquests.compat.ftb.FtbCompat;
import com.creeperyang.contactquests.compat.kubejs.KubeJSNpcSavedData;
import com.creeperyang.contactquests.data.ChoiceRewardSavedData;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.data.RewardDistributionManager;
import com.creeperyang.contactquests.mailbox.PostboxRouting;
import com.creeperyang.contactquests.quest.reward.PostcardReward;
import com.creeperyang.contactquests.quest.reward.RedPacketReward;
import com.creeperyang.contactquests.quest.task.PostcardTask;
import com.creeperyang.contactquests.utils.PostcardUtils;
import com.flechazo.contact.common.item.PostcardItem;
import com.flechazo.contact.common.screenhandler.PostboxScreenHandler;
import com.flechazo.contact.helper.NetworkHelper;
import com.flechazo.contact.platform.PlatformHelper;
import com.google.gson.JsonParser;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.network.chat.Component;

import static com.creeperyang.contactquests.test.ContactQuestsLlmSettingsGameTests.listener;
import static com.creeperyang.contactquests.test.ContactQuestsReliabilityGameTests.pending;

/** 与 Contact 的衔接：注入是否接入、寄信与补全的路由，以及 Contact 改变后只停用受影响的功能。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsContactCompatGameTests {
    private ContactQuestsContactCompatGameTests() {}

    private static Map<Feature, String> disabled() { return ContactCompat.INSTANCE.getGuard().getDisabled(); }

    private static List<String> notInstalled(String config) throws Exception {
        var missing = new ArrayList<String>();
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                ContactCompat.class.getResourceAsStream(config)), StandardCharsets.UTF_8)) {
            for (var name : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("mixins")) {
                if (!OptionalMixinPlugin.isActive(name.getAsString())) missing.add(name.getAsString());
            }
        }
        return missing;
    }

    private static ItemStack postcard(String text) {
        return PostcardItem.setText(PostcardItem.getPostcard(ResourceLocation.parse("contact:default"), false), text);
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void contactHooksAreInstalled(GameTestHelper helper) throws Exception {
        var missing = notInstalled("/contactquests.contact.mixins.json");
        helper.assertTrue(missing.isEmpty() && disabled().isEmpty(), "Contact hooks are not installed: " + missing + ", disabled: " + disabled());
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void ftbQuestsHooksAreInstalled(GameTestHelper helper) throws Exception {
        var missing = notInstalled("/contactquests.ftb.mixins.json");
        var disabled = FtbCompat.INSTANCE.getGuard().getDisabled();
        helper.assertTrue(missing.isEmpty() && disabled.isEmpty(), "FTB Quests hooks are not installed: " + missing + ", disabled: " + disabled);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void postboxSendsNpcMailAndSuggestsNpcs(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var player = listener(level);
        var npcs = KubeJSNpcSavedData.Companion.get(level);
        String prefix = "CQPost" + player.getUUID().toString().substring(0, 8);
        String visible = prefix + "Visible", longer = prefix + "VisibleLonger", hidden = prefix + "Hidden";
        npcs.setNpcData(visible, 0, true);
        npcs.setNpcData(longer, 0, true);
        npcs.setNpcData(hidden, 0, false);
        npcs.setNpcData("", 0, true);
        try {
            var postbox = new PostboxScreenHandler(88, player.getInventory(), false);
            player.containerMenu = postbox;
            int queued = PlatformHelper.getMailList().size();
            for (String name : List.of(visible, hidden)) {
                postbox.parcel.setItem(0, postcard("to " + name));
                NetworkHelper.handleNormalEnquiry(player, name.toLowerCase(Locale.ROOT), name, false);
                helper.assertTrue(!postbox.parcel.getItem(0).isEmpty(), "Looking up a recipient already sent the letter");
                NetworkHelper.handleNormalEnquiry(player, name.toLowerCase(Locale.ROOT), name, true);
                helper.assertTrue(postbox.parcel.getItem(0).isEmpty(), "Mail to " + name + " was not accepted from Contact's send button");
            }
            postbox.parcel.setItem(0, postcard("incomplete"));
            for (String name : List.of(prefix, visible.toUpperCase(Locale.ROOT), "CQNobody")) {
                NetworkHelper.handleNormalEnquiry(player, name.toLowerCase(Locale.ROOT), name, true);
            }
            NetworkHelper.handleSendMail(player, "CQNobody", 0);
            helper.assertTrue(!postbox.parcel.getItem(0).isEmpty() && PlatformHelper.getMailList().size() == queued,
                    "An incomplete or unknown recipient consumed the letter or reached Contact's queue");

            var names = new ArrayList<>(List.of(prefix + "Player", "x1", "x2"));
            var ticks = new ArrayList<>(List.of(1, 2, 3));
            PostboxRouting.addRecipients(player, prefix.toLowerCase(Locale.ROOT), names, ticks);
            helper.assertTrue(names.equals(List.of(visible, longer, prefix + "Player", "x1")) && ticks.equals(List.of(0, 0, 1, 2)),
                    "Unexpected suggestions: " + names + ticks);
            names = new ArrayList<>(); ticks = new ArrayList<>();
            PostboxRouting.addRecipients(player, longer.toLowerCase(Locale.ROOT), names, ticks);
            helper.assertTrue(names.equals(List.of(longer)), "An exact name was not suggested alone: " + names);
            names = new ArrayList<>(); ticks = new ArrayList<>();
            PostboxRouting.addRecipients(player, hidden.toLowerCase(Locale.ROOT), names, ticks);
            helper.assertTrue(names.equals(List.of(hidden)), "A fully typed hidden recipient is missing: " + names);
            names = new ArrayList<>(); ticks = new ArrayList<>();
            PostboxRouting.addRecipients(player, "", names, ticks);
            helper.assertTrue(!names.isEmpty() && names.stream().noneMatch(String::isBlank) && names.size() == ticks.size() && names.size() <= 4,
                    "An unnamed recipient was suggested: " + names);
        } finally {
            player.containerMenu = player.inventoryMenu;
            for (String name : List.of(visible, longer, hidden, "")) npcs.removeNpcData(name);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void rejectedClaimPostcardsExplainThemselves(GameTestHelper helper) {
        var f = ContactQuestsFeatureGameTests.fixture(helper);
        var player = listener(f.level());
        var data = dev.ftb.mods.ftbquests.quest.ServerQuestFile.INSTANCE.getOrCreateTeamData(
                FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow());
        data.setLocked(false);
        var reward = ContactQuestsFeatureGameTests.choice(f);
        data.setCompleted(f.quest().getId(), new Date());
        var store = ChoiceRewardSavedData.Companion.get(f.level());
        var npcs = KubeJSNpcSavedData.Companion.get(f.level());
        String npc = "CQClaim_" + player.getUUID();
        npcs.setNpcData(npc, 0, true);
        try {
            var postbox = new PostboxScreenHandler(88, player.getInventory(), false);
            player.containerMenu = postbox;
            var request = store.request(player, reward, 0);
            var card = postcard("my choice");
            ChoiceRewardSavedData.bindCard(card, request);
            postbox.parcel.setItem(0, card);
            NetworkHelper.handleNormalEnquiry(player, npc.toLowerCase(Locale.ROOT), npc, true);
            helper.assertTrue(player.messages.equals(List.of("contactquests.choice.wrong_recipient"))
                            && ChoiceRewardSavedData.hasChoiceMarker(postbox.parcel.getItem(0)),
                    "A usable claim postcard lost its mark or was rejected without a reason: " + player.messages);

            player.messages.clear();
            var custom = postcard("old choice");
            ChoiceRewardSavedData.bindCard(custom, request);
            var tag = custom.get(DataComponents.CUSTOM_DATA).copyTag();
            tag.putString("OtherMod", "kept");
            tag.getCompound("ContactQuestsChoice").putUUID("request", UUID.randomUUID());
            custom.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            postbox.parcel.setItem(0, custom);
            NetworkHelper.handleNormalEnquiry(player, npc.toLowerCase(Locale.ROOT), npc, true);
            var released = postbox.parcel.getItem(0);
            helper.assertTrue(player.messages.equals(List.of("contactquests.choice.expired")) && !ChoiceRewardSavedData.hasChoiceMarker(released)
                            && PostcardItem.getText(released).equals("old choice")
                            && released.get(DataComponents.CUSTOM_DATA).copyTag().getString("OtherMod").equals("kept"),
                    "A stale claim postcard was not turned back into an ordinary one: " + player.messages);
            NetworkHelper.handleNormalEnquiry(player, npc.toLowerCase(Locale.ROOT), npc, true);
            helper.assertTrue(postbox.parcel.getItem(0).isEmpty(), "The released postcard still could not be sent");

            player.messages.clear();
            postbox.parcel.setItem(0, postcard("no choice"));
            NetworkHelper.handleSendMail(player, "CQ-Choice-Unknown", 0);
            helper.assertTrue(player.messages.equals(List.of("contactquests.choice.needs_card")) && !postbox.parcel.getItem(0).isEmpty(),
                    "An ordinary postcard to a claim address vanished or was ignored silently: " + player.messages);
        } finally {
            player.containerMenu = player.inventoryMenu;
            npcs.removeNpcData(npc);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void changedCardsStillDeliverTheirContents(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var player = listener(level);
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow().getId();
        var quest = ContactQuestsBoundaryTests.quest(level, "cards" + UUID.randomUUID());
        var letter = new PostcardReward(ServerQuestFile.INSTANCE.newID(), quest);
        letter.setPostcardText("Line one\\nLine two");
        letter.setTargetAddressee("CQCards");
        var packet = new RedPacketReward(ServerQuestFile.INSTANCE.newID(), quest);
        packet.setItem(new ItemStack(Items.DIAMOND));
        packet.setCount(3);
        packet.setTargetAddressee("CQCards");
        disabled().put(Feature.CARDS, "expected test change");
        try {
            var paper = PostcardUtils.create(PostcardUtils.INSTANCE.getDEFAULT_STYLE_ID(), false, "Line one\nLine two", "CQCards");
            helper.assertTrue(paper.is(Items.PAPER) && paper.get(DataComponents.LORE).lines().stream().map(Component::getString).toList()
                    .equals(List.of("Line one", "Line two")), "The letter text was lost: " + paper.getComponentsPatch());
            helper.assertTrue(letter.claim(player, false) && packet.claim(player, false), "Rewards could not be claimed");
            RewardDistributionManager.INSTANCE.flush(level);
            helper.assertTrue(pending(level, player.getUUID(), team, Items.PAPER) == 1 && pending(level, player.getUUID(), team, Items.DIAMOND) == 3,
                    "Rewards were lost when Contact could not make a card or red packet");
            helper.assertTrue(PostcardUtils.INSTANCE.styleIds().equals(List.of(""))
                    && !new PostcardTask(ServerQuestFile.INSTANCE.newID(), quest).getValidDisplayItems().isEmpty(), "Quest screens depend on Contact's card data");
        } finally {
            disabled().remove(Feature.CARDS);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void contactChangesOnlyDisableTheAffectedFeature(GameTestHelper helper) throws Exception {
        var level = helper.getLevel().getServer().overworld();
        var player = listener(level);
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow().getId();
        var npcs = KubeJSNpcSavedData.Companion.get(level);
        String npc = "CQGone_" + player.getUUID();
        npcs.setNpcData(npc, 0, true);
        try {
            String result = ContactCompat.call(Feature.DELIVERY, "kept", () -> { throw new NoSuchMethodError("PlatformHelper.addMailboxContents"); });
            helper.assertTrue(result.equals("kept") && !ContactCompat.isAvailable(Feature.DELIVERY)
                            && Arrays.stream(Feature.values()).filter(f -> f != Feature.DELIVERY).allMatch(ContactCompat::isAvailable),
                    "A changed Contact method escaped or disabled unrelated features: " + disabled());
            helper.assertTrue(ContactCompat.call(Feature.DELIVERY, "skipped", () -> "called again").equals("skipped"), "A disabled feature kept calling Contact");
            var attempts = new ArrayList<String>();
            ContactCompat.attempt(Feature.DELIVERY, null, () -> attempts.add("cleanup"));
            String recovered = ContactCompat.attempt(Feature.DELIVERY, "recovered", () -> { throw new NoSuchFieldError("MailboxBlock.HALF"); });
            helper.assertTrue(attempts.size() == 1 && recovered.equals("recovered"), "Cleanup was skipped or a changed Contact field escaped after the feature was off");
            boolean propagated = false;
            try { ContactCompat.call(Feature.CHOICE, "", () -> { throw new IllegalStateException("not a Contact change"); }); }
            catch (IllegalStateException expected) { propagated = true; }
            helper.assertTrue(propagated && ContactCompat.isAvailable(Feature.CHOICE), "An ordinary failure was reported as a Contact change");

            RewardDistributionManager.INSTANCE.distribute(player, new ItemStack(Items.DIAMOND, 3), npc, false);
            RewardDistributionManager.INSTANCE.flush(level);
            for (int i = 0; i < 3; i++) RewardDeliverySavedData.Companion.get(level).tick(level);
            helper.assertTrue(pending(level, player.getUUID(), team, Items.DIAMOND) == 3, "Mail was lost while delivery was off");

            disabled().put(Feature.SENDING, "expected test change");
            var names = new ArrayList<String>();
            PostboxRouting.addRecipients(player, npc.toLowerCase(Locale.ROOT), names, new ArrayList<>());
            helper.assertTrue(names.isEmpty(), "NPCs were suggested although their mail cannot be handled");
            player.containerMenu = new PostboxScreenHandler(88, player.getInventory(), false);
            ((PostboxScreenHandler) player.containerMenu).parcel.setItem(0, postcard("kept"));
            int queued = PlatformHelper.getMailList().size();
            NetworkHelper.handleNormalEnquiry(player, npc.toLowerCase(Locale.ROOT), npc, true);
            NetworkHelper.handleSendMail(player, npc, 0);
            helper.assertTrue(!((PostboxScreenHandler) player.containerMenu).parcel.getItem(0).isEmpty()
                    && PlatformHelper.getMailList().size() == queued, "Contact stored mail for a recipient without an account");
            String notice = ContactCompat.INSTANCE.unavailable(List.of(Feature.SENDING, Feature.DELIVERY)).toString();
            helper.assertTrue(notice.contains("contactquests.compat.unavailable") && notice.contains("feature.sending")
                    && notice.contains("feature.delivery"), "Administrators would not see which features are off: " + notice);
        } finally {
            player.containerMenu = player.inventoryMenu;
            disabled().remove(Feature.DELIVERY);
            disabled().remove(Feature.SENDING);
            npcs.removeNpcData(npc);
        }
        helper.succeed();
    }
}
