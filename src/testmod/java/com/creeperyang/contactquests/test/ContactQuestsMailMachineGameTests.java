package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.config.ContactConfig;
import com.creeperyang.contactquests.data.ChoiceRewardSavedData;
import com.creeperyang.contactquests.machine.CollectorMenu;
import com.creeperyang.contactquests.machine.MachineState;
import com.creeperyang.contactquests.machine.MailCollectorBlockEntity;
import com.creeperyang.contactquests.machine.MailDispatcherBlockEntity;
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
import java.util.stream.Stream;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ClickType;
import net.neoforged.neoforge.items.IItemHandler;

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
            // 当作在线玩家时，其他模组会读取连接的通道。
            try {
                var channel = Connection.class.getDeclaredField("channel");
                channel.setAccessible(true);
                channel.set(connection.getConnection(), new io.netty.channel.embedded.EmbeddedChannel());
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(error);
            }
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

    static IItemHandler handler(ServerLevel level, BlockPos pos) { return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.DOWN); }

    private static Stream<ItemStack> seen(ServerLevel level, BlockPos pos) {
        var handler = handler(level, pos);
        return IntStream.range(0, handler.getSlots()).mapToObj(handler::getStackInSlot).filter(s -> !s.isEmpty());
    }

    /** 机器从取件台看得到多少 [item]，不取出来。 */
    static int waiting(ServerLevel level, BlockPos pos, Item item) { return seen(level, pos).filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum(); }

    /** 把取件台给的全部取走。 */
    static SimpleContainer takeAll(ServerLevel level, BlockPos pos) {
        var handler = handler(level, pos);
        var taken = new SimpleContainer(handler.getSlots());
        for (int slot = 0; slot < handler.getSlots(); slot++) taken.setItem(slot, handler.extractItem(slot, 99, false));
        return taken;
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
        var status = collector.run(level);
        helper.assertTrue(status.getState() == MachineState.GOODS && status.getArgs()[0].equals(4), "The collector did not work beside the upper half");
        // 没有机器来取时，邮箱里的东西一件都不动。
        var before = letters(team).stream().map(ItemStack::copy).toList();
        helper.assertTrue(waiting(level, collector.getBlockPos(), Items.DIAMOND) == 65 && seen(level, collector.getBlockPos()).count() == 6, "The collector shows the wrong goods");
        for (int i = 0; i < 30; i++) collector.serverTick(level);
        helper.assertTrue(ItemStack.listMatches(before, letters(team)), "Mail was opened although nothing asked for it");
        var goods = takeAll(level, collector.getBlockPos());
        helper.assertTrue(collector.run(level).getState() == MachineState.READY, "Goods are left in the mailbox");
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
        helper.assertTrue(collector.run(level).getState() == MachineState.OTHER_MAILBOX && takeAll(level, collector.getBlockPos()).isEmpty()
                && letters(other).size() == 1, "The collector touched another team's mailbox");
        helper.assertTrue(collector(level, upper.above(2), own).run(level).getState() == MachineState.NO_MAILBOX, "A distant mailbox was used");

        // 同时贴着两支队伍的邮箱时只取自己的。
        BlockPos second = mailbox(helper, 3);
        bind(owner, second);
        PlatformHelper.addMailboxContents(own, mail(ItemRegistry.LETTER.get(), new ItemStack(Items.EMERALD)));
        helper.assertTrue(collector.run(level).getState() == MachineState.GOODS && count(takeAll(level, collector.getBlockPos()), Items.EMERALD) == 1
                && letters(own).isEmpty() && letters(other).size() == 1, "The collector did not find its own mailbox among two");

        ContactConfig.INSTANCE.getMailAutomation().set(false);
        try {
            PlatformHelper.addMailboxContents(own, mail(ItemRegistry.LETTER.get(), new ItemStack(Items.EMERALD)));
            helper.assertTrue(collector.run(level).getState() == MachineState.DISABLED && takeAll(level, collector.getBlockPos()).isEmpty() && letters(own).size() == 1, "The server switch did not stop the collector");
        } finally {
            ContactConfig.INSTANCE.getMailAutomation().set(true);
        }
        ContactQuestsExtendedGameTests.cleanupMailbox(own);
        ContactQuestsExtendedGameTests.cleanupMailbox(other);
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void collectorTakesOnlyWhatIsAsked(GameTestHelper helper) throws Exception {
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
        BlockPos pos = collector.getBlockPos();
        var handler = handler(level, pos);
        var mailbox = PlatformHelper.getMailboxContents(team);
        var random = net.minecraft.util.RandomSource.create(7);
        var slots = new ArrayList<>(IntStream.range(0, handler.getSlots()).boxed().toList());
        helper.assertTrue(slots.size() == 96 && level.getBlockState(pos).getAnalogOutputSignal(level, pos) == 0, "Wrong size or signal before the first look");
        collector.run(level);
        helper.assertTrue(level.getBlockState(pos).getAnalogOutputSignal(level, pos) == 15, "A full mailbox gives signal " + level.getBlockState(pos).getAnalogOutputSignal(level, pos));
        int cobble = 0, swords = 0, pearls = 0;
        for (int round = 0; round < 4 && !letters(team).isEmpty(); round++) {
            java.util.Collections.shuffle(slots, new java.util.Random(round));
            for (int slot : slots) {
                var before = slots.stream().map(handler::getStackInSlot).toList();
                int amount = round < 3 ? 1 + random.nextInt(64) : 64;
                ItemStack planned = handler.extractItem(slot, amount, true);
                helper.assertTrue(ItemStack.listMatches(before, slots.stream().map(handler::getStackInSlot).toList()), "Asking changed the mailbox");
                ItemStack taken = handler.extractItem(slot, amount, false);
                helper.assertTrue(ItemStack.matches(planned, taken) && taken.getCount() <= Math.min(amount, taken.getMaxStackSize()), "A simulated extraction differed from the real one");
                // 只有这一格变少，别的格子不会换位置。
                for (int i = 0; i < slots.size(); i++) {
                    var now = handler.getStackInSlot(slots.get(i));
                    helper.assertTrue(slots.get(i) == slot ? now.getCount() == before.get(i).getCount() - taken.getCount() : ItemStack.matches(now, before.get(i)), "Slot " + slots.get(i) + " changed after taking from " + slot);
                }
                if (taken.is(Items.COBBLESTONE)) cobble += taken.getCount();
                if (taken.is(Items.IRON_SWORD)) swords += taken.getCount();
                if (taken.is(Items.ENDER_PEARL)) pearls += taken.getCount();
                helper.assertTrue(inside(mailbox, Items.COBBLESTONE) + cobble == 24 * 80 && inside(mailbox, Items.IRON_SWORD) + swords == 24
                        && inside(mailbox, Items.ENDER_PEARL) + pearls == 120, "Items changed after taking from " + slot);
            }
            helper.assertTrue(handler.insertItem(0, new ItemStack(Items.DIRT), false).getCount() == 1, "The collector accepted items from outside");
            helper.assertTrue(collector.saveWithFullMetadata(level.registryAccess()).getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty(), "The collector stored something");
        }
        helper.assertTrue(cobble == 24 * 80 && swords == 24 && pearls == 120 && letters(team).isEmpty(), "Not everything came out: " + cobble + " " + swords + " " + pearls);
        collector.run(level);
        helper.assertTrue(level.getBlockState(pos).getAnalogOutputSignal(level, pos) == 0, "An empty mailbox still gives a signal");
        ContactQuestsExtendedGameTests.cleanupMailbox(team);
        helper.succeed();
    }

    /** 界面只显示邮箱里有什么，怎么点都拿不走。 */
    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void collectorScreenIsOnlyAView(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        Person owner = new Person(level);
        UUID team = party(owner).getId();
        BlockPos upper = mailbox(helper, 1), pos = upper.below().east();
        bind(owner, upper);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        PlatformHelper.addMailboxContents(team, mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.DIAMOND, 4), new ItemStack(Items.EMERALD, 6)));
        for (int i = 1; i <= 9; i++) PlatformHelper.addMailboxContents(team, mail(ItemRegistry.LETTER.get(), new ItemStack(Items.APPLE, i)));
        var collector = collector(level, pos, team);
        owner.setPos(Vec3.atCenterOf(pos.above()));
        collector.use(owner);
        helper.assertTrue(owner.containerMenu instanceof CollectorMenu, "The screen did not open: " + owner.heard);
        var menu = (CollectorMenu) owner.containerMenu;
        helper.assertTrue(menu.stillValid(owner) && menu.getSlot(0).getItem().is(Items.DIAMOND) && menu.getSlot(1).getItem().is(Items.EMERALD) && menu.getSlot(8).getItem().getCount() == 7, "The screen shows the wrong goods");
        var before = letters(team).stream().map(ItemStack::copy).toList();
        for (ClickType type : List.of(ClickType.PICKUP, ClickType.QUICK_MOVE, ClickType.SWAP, ClickType.THROW, ClickType.PICKUP_ALL)) for (int slot = 0; slot < 9; slot++) {
            menu.clicked(slot, 0, type, owner);
            menu.broadcastChanges();
        }
        owner.getInventory().setItem(9, new ItemStack(Items.DIRT, 5));
        menu.clicked(9, 0, ClickType.QUICK_MOVE, owner);
        helper.assertTrue(menu.getCarried().isEmpty() && owner.getInventory().countItem(Items.DIRT) == 5 && owner.getInventory().items.stream().filter(s -> !s.isEmpty()).count() == 1
                && ItemStack.listMatches(before, letters(team)), "Something moved between the screen and the inventory");
        // 机器取走以后，界面跟着变。
        helper.assertTrue(handler(level, pos).extractItem(0, 99, false).getCount() == 4, "The goods could not be taken while the screen is open");
        menu.broadcastChanges();
        helper.assertTrue(menu.getSlot(0).getItem().is(Items.EMERALD) && menu.getSlot(8).getItem().getCount() == 8, "The screen did not follow the mailbox");
        level.removeBlock(pos, false);
        helper.assertTrue(!menu.stillValid(owner), "The screen stays open without its block");
        owner.closeContainer();
        ContactQuestsExtendedGameTests.cleanupMailbox(team);
        helper.succeed();
    }

    /** 寄件台里的东西：队员亲手拆掉在地上，其他情况都寄回队伍邮箱。 */
    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void brokenDispatcherSendsItsGoodsHome(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        Person owner = new Person(level), member = new Person(level), stranger = new Person(level);
        PartyTeam party = party(owner);
        UUID team = party.getId();
        ContactQuestsBoundaryTests.join(party, owner, member);
        BlockPos upper = mailbox(helper, 5), pos = helper.absolutePos(new BlockPos(2, 2, 6));
        bind(owner, upper);
        ContactQuestsAdminGameTests.join(owner);
        ServerPlayer hand = player(level);
        record Case(String who, Runnable breaker, boolean dropped) {}
        var cases = List.of(
                new Case("a member", () -> member.gameMode.destroyBlock(pos), true),
                new Case("a stranger", () -> stranger.gameMode.destroyBlock(pos), false),
                new Case("a fake player", () -> hand.gameMode.destroyBlock(pos), false),
                new Case("a machine", () -> level.destroyBlock(pos, true), false),
                new Case("a command", () -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3), false));
        int mailed = 0;
        for (var test : cases) {
            for (ServerPlayer person : List.of(member, stranger, hand)) person.setPos(Vec3.atCenterOf(pos.above()));
            owner.heard.clear();
            MailDispatcherBlockEntity machine = place(level, pos, ModMachines.INSTANCE.getDISPATCHER().get(), team, owner.getUUID());
            machine.getInventory().setItem(3, new ItemStack(Items.DIAMOND, 7));
            machine.getInventory().setItem(13, new ItemStack(ItemRegistry.WRAPPING_PAPER.get(), 2));
            test.breaker.run();
            helper.assertTrue(level.getBlockState(pos).isAir(), test.who + " could not break the dispatcher");
            int dropped = dropped(level, pos, Items.DIAMOND);
            helper.assertTrue(dropped == (test.dropped ? 7 : 0), dropped + " diamonds fell out when broken by " + test.who);
            helper.assertTrue(owner.heard.toString().contains("contactquests.machine.returned") != test.dropped, "Broken by " + test.who + ", the team heard " + owner.heard);
            if (!test.dropped) mailed++;
        }
        // 没有绑定队伍的没处可寄。
        MailDispatcherBlockEntity loose = place(level, pos, ModMachines.INSTANCE.getDISPATCHER().get(), null, null);
        loose.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 2));
        stranger.gameMode.destroyBlock(pos);
        helper.assertTrue(dropped(level, pos, Items.DIAMOND) == 2, "The goods of an unbound dispatcher are gone");
        int expected = mailed;
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ContactQuestsBoundaryTests.items(team, Items.DIAMOND) == 7 * expected
                && ContactQuestsBoundaryTests.items(team, ItemRegistry.WRAPPING_PAPER.get()) == 2 * expected, "The goods have not arrived in the mailbox")).thenExecute(() -> {
            try {
                ContactQuestsAdminGameTests.leave(owner);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            ContactQuestsExtendedGameTests.cleanupMailbox(team);
        }).thenSucceed();
    }

    /** 数出掉在地上的 [item]，然后全部清掉。 */
    private static int dropped(ServerLevel level, BlockPos pos, Item item) {
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2));
        int total = drops.stream().map(ItemEntity::getItem).filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
        drops.forEach(ItemEntity::discard);
        return total;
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

        // 拆除后掉落未绑定的方块。
        level.destroyBlock(pos, true, owner);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).stream().map(ItemEntity::getItem).toList();
        helper.assertTrue(drops.stream().filter(s -> s.is(item)).count() == 1
                && drops.stream().filter(s -> s.is(item)).allMatch(s -> s.getComponentsPatch().isEmpty()), "Breaking kept the binding: " + drops);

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

        // 队伍解散后改归放置者现在的队伍。
        machine.bind(party.getId(), member.getUUID());
        party.leave(member.getUUID());
        party.leave(owner.getUUID());
        helper.assertTrue(machine.findTeam() != null && team(member).equals(machine.getTeam()), "The machine did not follow its placer after the team was disbanded");
        helper.succeed();
    }

    /** 物品上的绑定只在绑定的人还是队员时算数，和谁来放无关。 */
    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void staleItemBindingsAreIgnored(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        Person owner = new Person(level), member = new Person(level), stranger = new Person(level);
        ServerPlayer hand = player(level);
        PartyTeam party = party(owner);
        UUID team = party.getId();
        ContactQuestsBoundaryTests.join(party, owner, member);
        BlockPos upper = mailbox(helper, 1), pos = upper.below().east(), floor = pos.below();
        bind(owner, upper);
        PlatformHelper.addMailboxContents(team, mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.DIAMOND, 5)));
        level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        Item item = ModMachines.INSTANCE.getCOLLECTOR_ITEM().get();
        member.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        click(member, level, floor, true);
        ItemStack bound = member.getMainHandItem().copy();

        // 队员还在队里：外人和假玩家放下都算这支队伍的。
        for (ServerPlayer placer : List.of(stranger, hand)) {
            helper.assertTrue(team.equals(placed(placer, level, floor, bound).getTeam()), "A member's binding did not count for " + placer);
            level.removeBlock(pos, false);
        }
        // 没有记下绑定者的标签不算绑定。
        ItemStack unsigned = bound.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, unsigned, data -> data.getCompound("ContactQuestsTeam").remove("by"));
        helper.assertTrue(placed(hand, level, floor, unsigned).getTeam() == null, "A binding without its author was accepted");
        level.removeBlock(pos, false);

        // 绑定的人离队后，这个方块不能再碰原队伍的邮件：真人放下归自己的队，假玩家放下保持未绑定。
        party.leave(member.getUUID());
        for (Person placer : List.of(member, stranger)) {
            placer.heard.clear();
            var machine = placed(placer, level, floor, bound);
            helper.assertTrue(team(placer).equals(machine.getTeam()) && machine.run(level).getState() == MachineState.OTHER_MAILBOX
                    && takeAll(level, pos).isEmpty() && letters(team).size() == 1, "An old binding still reached the mail of the team its author left");
            helper.assertTrue(placer.heard.toString().contains("contactquests.machine.bound"), "The placer was not told whose machine it is now");
            level.removeBlock(pos, false);
        }
        var loose = placed(hand, level, floor, bound);
        helper.assertTrue(loose.getTeam() == null && loose.run(level).getState() == MachineState.UNBOUND && letters(team).size() == 1,
                "A machine placed an old binding and it still counted");
        level.removeBlock(pos, false);
        // 换成还在队里的人绑定的，照常取件。
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        click(owner, level, floor, true);
        ItemStack fresh = owner.getMainHandItem().copy();
        var working = placed(stranger, level, floor, fresh);
        helper.assertTrue(working.run(level).getState() == MachineState.GOODS && count(takeAll(level, pos), Items.DIAMOND) == 5 && letters(team).isEmpty(),
                "A current member's binding did not work");
        // 队伍解散后跟着绑定的人走，不归放下它的外人；还没放下的方块也一样。
        party.leave(owner.getUUID());
        helper.assertTrue(working.findTeam() != null && team(owner).equals(working.getTeam()), "The machine followed whoever placed it instead of its author");
        level.removeBlock(pos, false);
        helper.assertTrue(team(owner).equals(placed(hand, level, floor, fresh).getTeam()), "The binding did not follow its author after the team was disbanded");
        level.removeBlock(pos, false);
        ContactQuestsExtendedGameTests.cleanupMailbox(team);
        helper.succeed();
    }

    private static MailMachineBlockEntity placed(ServerPlayer player, ServerLevel level, BlockPos floor, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack.copyWithCount(1));
        click(player, level, floor, false);
        return (MailMachineBlockEntity) level.getBlockEntity(floor.above());
    }

    /** 个人队伍的主人加入别的队以后，设备和个人邮箱一样仍然是他的，路人不能连货一起认领走。 */
    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void strangersCannotClaimAbandonedMachines(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        Person placer = new Person(level), leader = new Person(level), passer = new Person(level);
        UUID solo = team(placer);
        BlockPos upper = mailbox(helper, 1), pos = upper.below().east(), floor = pos.below();
        bind(placer, upper);
        level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        Item item = ModMachines.INSTANCE.getDISPATCHER_ITEM().get();
        for (Person claimer : List.of(leader, placer)) {
            var machine = placed(placer, level, floor, new ItemStack(item));
            helper.assertTrue(solo.equals(machine.getTeam()), "The machine did not belong to the personal team");
            machine.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 9));
            PartyTeam party = party(leader);
            ContactQuestsBoundaryTests.join(party, leader, placer);
            PlatformHelper.addMailboxContents(solo, mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.EMERALD, 3)));

            // 停止工作，邮箱和里面的信也还是原主人的。
            helper.assertTrue(machine.run(level).getState() == MachineState.NO_TEAM && solo.equals(machine.getTeam())
                    && solo.equals(PlatformHelper.getMailboxOwner(level.dimension(), upper)) && letters(solo).size() == 1, "An inactive personal team kept working");
            var before = machine.saveWithFullMetadata(level.registryAccess());
            passer.heard.clear();
            level.getBlockState(pos).useWithoutItem(level, passer, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
            helper.assertTrue(before.equals(machine.saveWithFullMetadata(level.registryAccess())) && passer.containerMenu == passer.inventoryMenu
                    && passer.heard.size() == 1 && passer.heard.getFirst().toString().contains("not_yours"), "A passer-by claimed the machine: " + passer.heard);
            // 存盘重读后规则不变。
            var restored = (MailMachineBlockEntity) BlockEntity.loadStatic(pos, machine.getBlockState(), before, level.registryAccess());
            restored.setLevel(level);
            restored.use(passer);
            helper.assertTrue(solo.equals(restored.getTeam()), "A passer-by claimed the machine after a restart");

            machine.use(claimer);
            helper.assertTrue(party.getId().equals(machine.getTeam()) && count(machine.getInventory(), Items.DIAMOND) == 9,
                    (claimer == placer ? "The placer" : "A teammate of the placer") + " could not bind the machine again");
            machine.getInventory().clearContent();
            level.removeBlock(pos, false);
            party.leave(placer.getUUID());
            party.leave(leader.getUUID());
            ContactQuestsExtendedGameTests.cleanupMailbox(party.getId());
            PlatformHelper.getMailboxContents(solo).clearContent();
        }
        ContactQuestsExtendedGameTests.cleanupMailbox(solo);
        helper.succeed();
    }
}
