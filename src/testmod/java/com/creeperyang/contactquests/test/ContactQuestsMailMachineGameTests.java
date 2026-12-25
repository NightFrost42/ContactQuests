package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.config.ContactConfig;
import com.creeperyang.contactquests.data.ChoiceRewardSavedData;
import com.creeperyang.contactquests.machine.MachineState;
import com.creeperyang.contactquests.machine.MailCollectorBlockEntity;
import com.creeperyang.contactquests.machine.MailMachineBlockEntity;
import com.creeperyang.contactquests.registry.ModMachines;
import com.flechazo.contact.common.item.ParcelItem;
import com.flechazo.contact.platform.PlatformHelper;
import com.flechazo.contact.common.registry.ItemRegistry;
import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.bind;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.mailbox;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.party;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.player;

/** 取件台与寄件台。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsMailMachineGameTests {
    private ContactQuestsMailMachineGameTests() {}

    /** 真人玩家（不是 FakePlayer），收到的提示记下来而不发送。 */
    static final class Person extends ServerPlayer {
        final List<Component> heard = new ArrayList<>();

        Person(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "CQ" + UUID.randomUUID().toString().substring(0, 8)),
                    ClientInformation.createDefault());
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            ((TeamManagerImpl) FTBTeamsAPI.api().getManager()).playerLoggedIn(null, getUUID(), getGameProfile().getName());
        }

        @Override public void sendSystemMessage(Component message) { heard.add(message); }
        @Override public void displayClientMessage(Component message, boolean actionBar) { heard.add(message); }
    }

    static UUID team(ServerPlayer player) {
        return FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElseThrow().getId();
    }

    @SuppressWarnings("unchecked")
    static <T extends MailMachineBlockEntity> T place(ServerLevel level, BlockPos pos, Block block, UUID team, UUID placer) {
        level.setBlock(pos, block.defaultBlockState(), 3);
        var machine = (T) level.getBlockEntity(pos);
        machine.bind(team, placer);
        return machine;
    }

    private static MailCollectorBlockEntity collector(ServerLevel level, BlockPos pos, UUID team) {
        return place(level, pos, ModMachines.INSTANCE.getCOLLECTOR().get(), team, null);
    }

    static ItemStack mail(Item shell, ItemStack... items) {
        ItemStack mail = new ItemStack(shell);
        mail.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(items)));
        return mail;
    }

    static int count(Container container, Item item) {
        return IntStream.range(0, container.getContainerSize()).mapToObj(container::getItem).filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static List<ItemStack> letters(UUID owner) {
        var contents = PlatformHelper.getMailboxContents(owner);
        return IntStream.range(0, contents.getContainerSize()).mapToObj(contents::getItem).filter(s -> !s.isEmpty()).toList();
    }

    private static ItemStack marked(Item item, String tag) {
        ItemStack stack = new ItemStack(item);
        CompoundTag data = new CompoundTag();
        data.put(tag, new CompoundTag());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    private static void click(ServerPlayer player, ServerLevel level, BlockPos floor, boolean sneaking) {
        player.setPos(Vec3.atCenterOf(floor.above(3)));
        player.setShiftKeyDown(sneaking);
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void collectorOpensOnlyGoodsMail(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = player(level);
        PartyTeam party = party(owner);
        UUID team = party.getId();
        BlockPos upper = mailbox(helper, 1);
        bind(owner, upper);
        Item parcel = ItemRegistry.PARCEL.get(), letter = ItemRegistry.LETTER.get(), postcard = ItemRegistry.POSTCARD.get();
        ItemStack mixed = mail(parcel, new ItemStack(Items.EMERALD, 3), new ItemStack(postcard), marked(Items.PAPER, "ContactQuestsUnlockTags"));
        ItemStack choice = marked(parcel, "ContactQuestsChoice");
        choice.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.GOLD_INGOT))));
        List<ItemStack> sent = List.of(
                mail(parcel, new ItemStack(Items.DIAMOND, 5), ItemStack.EMPTY, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.DIAMOND, 60)),
                mail(letter, new ItemStack(Items.APPLE, 2)),
                mail(ItemRegistry.ENDER_PARCEL.get(), new ItemStack(Items.ENDER_PEARL, 16)),
                new ItemStack(postcard), mail(letter, new ItemStack(postcard)), mail(ItemRegistry.RED_PACKET.get(), new ItemStack(Items.GOLD_NUGGET, 9)),
                mail(parcel, mail(parcel, new ItemStack(Items.COAL, 7))), mixed, choice, mail(parcel));
        sent.forEach(stack -> PlatformHelper.addMailboxContents(team, stack.copy()));

        var collector = collector(level, upper.east(), team);
        helper.assertTrue(collector.run(level).getState() == MachineState.READY, "The collector did not work beside the upper half");
        var goods = collector.getInventory();
        helper.assertTrue(count(goods, Items.DIAMOND) == 65 && count(goods, Items.IRON_SWORD) == 1 && count(goods, Items.APPLE) == 2
                && count(goods, Items.ENDER_PEARL) == 16 && count(goods, Items.EMERALD) == 3, "Some goods were not unpacked");
        helper.assertTrue(count(goods, Items.GOLD_NUGGET) == 0 && count(goods, Items.GOLD_INGOT) == 0 && count(goods, Items.COAL) == 0
                && count(goods, Items.PAPER) == 0 && count(goods, postcard) == 0 && count(goods, parcel) == 0, "Personal mail was taken");
        List<ItemStack> left = letters(team);
        // 剩下：明信片、装明信片的信、红包、套着的包裹、混装包裹、自选卡标记的包裹、本来就空的包裹。
        helper.assertTrue(left.size() == 7 && ItemStack.matches(left.get(1), mail(letter, new ItemStack(postcard)))
                && ItemStack.matches(left.get(2), mail(ItemRegistry.RED_PACKET.get(), new ItemStack(Items.GOLD_NUGGET, 9)))
                && ItemStack.matches(left.get(5), choice), "Mail for the player to open changed: " + left);
        var mixedLeft = left.get(4).get(DataComponents.CONTAINER).nonEmptyStream().toList();
        helper.assertTrue(mixedLeft.size() == 2 && mixedLeft.get(0).is(postcard) && mixedLeft.get(1).is(Items.PAPER), "The mixed parcel lost its letter or clue");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void collectorIgnoresOtherTeams(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = player(level), stranger = player(level);
        UUID own = party(owner).getId(), other = party(stranger).getId();
        BlockPos upper = mailbox(helper, 1);
        bind(stranger, upper);
        PlatformHelper.addMailboxContents(other, mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.DIAMOND, 5)));
        var collector = collector(level, upper.below().east(), own);
        helper.assertTrue(collector.run(level).getState() == MachineState.OTHER_MAILBOX && collector.getInventory().isEmpty()
                && letters(other).size() == 1, "The collector touched another team's mailbox");
        helper.assertTrue(collector(level, upper.above(2), own).run(level).getState() == MachineState.NO_MAILBOX, "A distant mailbox was used");

        // 同时贴着两支队伍的邮箱时只取自己的。
        BlockPos second = mailbox(helper, 3);
        bind(owner, second);
        PlatformHelper.addMailboxContents(own, mail(ItemRegistry.LETTER.get(), new ItemStack(Items.EMERALD)));
        helper.assertTrue(collector.run(level).getState() == MachineState.READY && count(collector.getInventory(), Items.EMERALD) == 1
                && letters(own).isEmpty() && letters(other).size() == 1, "The collector did not find its own mailbox among two");

        ContactConfig.INSTANCE.getMailAutomation().set(false);
        try {
            PlatformHelper.addMailboxContents(own, mail(ItemRegistry.LETTER.get(), new ItemStack(Items.EMERALD)));
            helper.assertTrue(collector.run(level).getState() == MachineState.DISABLED && letters(own).size() == 1, "The server switch did not stop the collector");
        } finally {
            ContactConfig.INSTANCE.getMailAutomation().set(true);
        }
        ContactQuestsExtendedGameTests.cleanupMailbox(own);
        ContactQuestsExtendedGameTests.cleanupMailbox(other);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void collectorKeepsEveryItemWhenFull(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = player(level);
        UUID team = party(owner).getId();
        BlockPos upper = mailbox(helper, 1);
        bind(owner, upper);
        for (int i = 0; i < 24; i++) {
            PlatformHelper.addMailboxContents(team, mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.COBBLESTONE, 40), new ItemStack(Items.IRON_SWORD),
                    new ItemStack(Items.COBBLESTONE, 40), new ItemStack(Items.ENDER_PEARL, 5)));
        }
        var collector = collector(level, upper.east(), team);
        int cobble = 0, swords = 0, pearls = 0;
        for (int round = 0; round < 400 && !(letters(team).isEmpty() && collector.getInventory().isEmpty()); round++) {
            collector.run(level);
            // 每轮都存盘再读回，任何时刻总数都不变。
            var restored = (MailCollectorBlockEntity) BlockEntity.loadStatic(collector.getBlockPos(), collector.getBlockState(),
                    collector.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            var mailbox = PlatformHelper.getMailboxContents(team);
            helper.assertTrue(count(restored.getInventory(), Items.COBBLESTONE) + inside(mailbox, Items.COBBLESTONE) + cobble == 24 * 80
                    && count(restored.getInventory(), Items.IRON_SWORD) + inside(mailbox, Items.IRON_SWORD) + swords == 24
                    && count(restored.getInventory(), Items.ENDER_PEARL) + inside(mailbox, Items.ENDER_PEARL) + pearls == 120, "Items changed in round " + round);
            var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, collector.getBlockPos(), Direction.DOWN);
            helper.assertTrue(handler.insertItem(0, new ItemStack(Items.DIRT), false).getCount() == 1, "The collector accepted items from outside");
            int slot = round % handler.getSlots();
            ItemStack planned = handler.extractItem(slot, 64, true), taken = handler.extractItem(slot, 64, false);
            helper.assertTrue(ItemStack.matches(planned, taken), "A simulated extraction differed from the real one");
            if (taken.is(Items.COBBLESTONE)) cobble += taken.getCount();
            if (taken.is(Items.IRON_SWORD)) swords += taken.getCount();
            if (taken.is(Items.ENDER_PEARL)) pearls += taken.getCount();
        }
        helper.assertTrue(cobble == 24 * 80 && swords == 24 && pearls == 120, "Not everything came out: " + cobble + " " + swords + " " + pearls);
        helper.succeed();
    }

    private static int inside(Container mailbox, Item item) {
        int total = 0;
        for (int i = 0; i < mailbox.getContainerSize(); i++) {
            total += mailbox.getItem(i).getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream()
                    .filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
        }
        return total;
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void hopperEmptiesCollector(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = player(level);
        UUID team = party(owner).getId();
        BlockPos upper = mailbox(helper, 1);
        bind(owner, upper);
        PlatformHelper.addMailboxContents(team, mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.DIAMOND, 4)));
        BlockPos hopper = upper.below().east().below();
        level.setBlock(hopper, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
        collector(level, hopper.above(), team);
        helper.succeedWhen(() -> helper.assertTrue(count((Container) level.getBlockEntity(hopper), Items.DIAMOND) == 4 && letters(team).isEmpty(),
                "The hopper has not received the goods yet"));
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void bindingFollowsTheRules(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        Person owner = new Person(level), member = new Person(level), stranger = new Person(level);
        PartyTeam party = party(owner);
        ContactQuestsBoundaryTests.join(party, owner, member);
        BlockPos floor = helper.absolutePos(new BlockPos(1, 1, 1)), pos = floor.above();
        level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        Item item = ModMachines.INSTANCE.getCOLLECTOR_ITEM().get();

        // 潜行右键只绑定，不放置；绑好后潜行右键照常放置。
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 2));
        click(owner, level, floor, true);
        helper.assertTrue(level.getBlockState(pos).isAir() && owner.getMainHandItem().getCount() == 2 && !owner.heard.isEmpty(), "Sneaking did not bind first");
        ItemStack bound = owner.getMainHandItem().copy();
        click(owner, level, floor, true);
        helper.assertTrue(level.getBlockEntity(pos) instanceof MailCollectorBlockEntity m && party.getId().equals(m.getTeam()), "A bound block could not be placed while sneaking");

        // 只有队员能用。
        var machine = (MailCollectorBlockEntity) level.getBlockEntity(pos);
        stranger.heard.clear();
        machine.use(stranger);
        helper.assertTrue(stranger.heard.size() == 1 && stranger.heard.getFirst().toString().contains("other_team") && party.getId().equals(machine.getTeam()),
                "A stranger could use the machine");

        // 拆除后掉落未绑定的方块，里面的物品也掉出来。
        machine.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 7));
        level.destroyBlock(pos, true, owner);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).stream().map(ItemEntity::getItem).toList();
        helper.assertTrue(drops.stream().filter(s -> s.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum() == 7
                && drops.stream().filter(s -> s.is(item)).count() == 1
                && drops.stream().filter(s -> s.is(item)).allMatch(s -> s.getComponentsPatch().isEmpty()), "Breaking lost items or kept the binding: " + drops);

        // 没有绑定直接放下时归放置者的队伍；假玩家放的保持未绑定，但认已经绑好的。
        stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        click(stranger, level, floor, false);
        machine = (MailCollectorBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(team(stranger).equals(machine.getTeam()), "Placing did not bind to the placer's team");
        level.removeBlock(pos, false);
        ServerPlayer hand = player(level);
        hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        click(hand, level, floor, true);
        machine = (MailCollectorBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(machine.getTeam() == null && machine.run(level).getState() == MachineState.UNBOUND, "A fake player bound the machine");
        machine.use(member);
        helper.assertTrue(party.getId().equals(machine.getTeam()), "Clicking an unbound machine did not bind it");
        level.removeBlock(pos, false);
        hand.setItemInHand(InteractionHand.MAIN_HAND, bound.copyWithCount(1));
        click(hand, level, floor, false);
        machine = (MailCollectorBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(party.getId().equals(machine.getTeam()), "A bound block lost its team when a machine placed it");

        // 队伍解散后改归放置者现在的队伍；没有放置者可查时停止工作，由队员重新认领。
        machine.bind(party.getId(), member.getUUID());
        party.leave(member.getUUID());
        party.leave(owner.getUUID());
        helper.assertTrue(machine.findTeam() != null && team(member).equals(machine.getTeam()), "The machine did not follow its placer after the team was disbanded");
        machine.bind(party.getId(), null);
        helper.assertTrue(machine.run(level).getState() == MachineState.NO_TEAM, "A disbanded team kept working");
        machine.use(owner);
        helper.assertTrue(team(owner).equals(machine.getTeam()), "The machine could not be claimed again");

        // 个人队伍的主人加入别的队伍后，原来的绑定不再有效。
        UUID solo = team(owner);
        party(owner);
        helper.assertTrue(solo.equals(machine.getTeam()) && machine.run(level).getState() == MachineState.NO_TEAM, "An inactive personal team kept working");
        helper.succeed();
    }
}
