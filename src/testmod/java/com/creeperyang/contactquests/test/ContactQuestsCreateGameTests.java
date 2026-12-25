package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.machine.AddressedParcel;
import com.creeperyang.contactquests.machine.MailCollectorBlockEntity;
import com.creeperyang.contactquests.registry.ModMachines;
import com.flechazo.contact.common.block.MailboxBlock;
import com.flechazo.contact.common.registry.BlockRegistry;
import com.flechazo.contact.common.registry.ItemRegistry;
import com.flechazo.contact.platform.PlatformHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;
import java.util.UUID;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.bind;
import static com.creeperyang.contactquests.test.ContactQuestsMailDispatcherGameTests.Bench;
import static com.creeperyang.contactquests.test.ContactQuestsMailDispatcherGameTests.pack;
import static com.creeperyang.contactquests.test.ContactQuestsMailMachineGameTests.count;
import static com.creeperyang.contactquests.test.ContactQuestsMailMachineGameTests.mail;
import static com.creeperyang.contactquests.test.ContactQuestsMailMachineGameTests.place;

/**
 * 取件台和寄件台与真正的机械动力 6 互通。只有装了机械动力时才登记（run-tests.py create）。
 * 方块都按名字放置，少数内部对象用反射取得，所以编译时不依赖机械动力。
 */
@PrefixGameTestTemplate(false)
public final class ContactQuestsCreateGameTests {
    private static final String EMPTY = "contactquestsgametests.empty", BATCH = "create";

    private ContactQuestsCreateGameTests() {}

    /** 按方块状态的写法放一个机械动力方块，例如 put(level, pos, "andesite_funnel", "facing", "up")。 */
    private static BlockPos put(ServerLevel level, BlockPos pos, String name, String... state) {
        var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("create", name)).orElseThrow();
        BlockState placed = block.defaultBlockState();
        for (int i = 0; i < state.length; i += 2) placed = with(placed, block.getStateDefinition().getProperty(state[i]), state[i + 1]);
        level.setBlock(pos, placed, 3);
        return pos;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
        return state.setValue(property, property.getValue(value).orElseThrow());
    }

    /** 沿 X 轴的一条传送带，由创造马达带动，向 [direction] 运行。两端都包括在内。 */
    private static void belt(ServerLevel level, BlockPos start, BlockPos end, Direction direction) throws Exception {
        for (BlockPos pulley : List.of(start, end)) put(level, pulley, "shaft", "axis", "z");
        Class.forName("com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem")
                .getMethod("createBelts", Level.class, BlockPos.class, BlockPos.class).invoke(null, level, start, end);
        // 正转时 X 轴上的传送带向西走。
        Direction motor = direction == Direction.WEST ? Direction.SOUTH : Direction.NORTH;
        put(level, start.relative(motor.getOpposite()), "creative_motor", "facing", motor.getName());
    }

    private static IItemHandler handler(ServerLevel level, BlockPos pos) { return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP); }

    private static float speed(ServerLevel level, BlockPos pos) {
        try {
            var machine = level.getBlockEntity(pos);
            return machine == null ? 0 : (float) machine.getClass().getMethod("getSpeed").invoke(machine);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    /** 一支队伍绑定好的邮箱，里面有一个装着 [items] 的包裹；取件台放在 [collector]。 */
    private static MailCollectorBlockEntity collector(Bench bench, BlockPos mailbox, BlockPos collector, ItemStack... items) {
        var level = bench.level;
        var state = BlockRegistry.GREEN_MAILBOX.get().defaultBlockState();
        level.setBlock(mailbox, state.setValue(MailboxBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(mailbox.above(), state.setValue(MailboxBlock.HALF, DoubleBlockHalf.UPPER), 3);
        bind(bench.owner, mailbox.above());
        PlatformHelper.addMailboxContents(bench.team, mail(ItemRegistry.PARCEL.get(), items));
        return place(level, collector, ModMachines.INSTANCE.getCOLLECTOR().get(), bench.team, null);
    }

    @GameTest(templateNamespace = ContactQuestsTestMod.MOD_ID, template = EMPTY, batch = BATCH)
    public static void createWasLoaded(GameTestHelper helper) throws Exception {
        String version = ModList.get().getModContainerById("create").orElseThrow().getModInfo().getVersion().toString();
        helper.assertTrue(version.startsWith("6."), "Unexpected Create version " + version);
        ItemStack box = pack("Somebody", new ItemStack(Items.IRON_INGOT, 3), ItemStack.EMPTY, new ItemStack(Items.DIAMOND));
        // 用机械动力自己的方法写地址、读内容，结果要和寄件台读到的一样。
        var type = Class.forName("com.simibubi.create.content.logistics.box.PackageItem");
        type.getMethod("addAddress", ItemStack.class, String.class).invoke(null, box, "CQSomeone");
        var parcel = AddressedParcel.Companion.read(box);
        helper.assertTrue((boolean) type.getMethod("isPackage", ItemStack.class).invoke(null, box) && parcel != null && !parcel.getSealed()
                && parcel.getAddress().equals("CQSomeone") && parcel.getAddress().equals(type.getMethod("getAddress", ItemStack.class).invoke(null, box))
                && parcel.getItems().size() == 2, "A Create package was read differently");
        var contents = (net.neoforged.neoforge.items.ItemStackHandler) type.getMethod("getContents", ItemStack.class).invoke(null, box);
        helper.assertTrue(contents.getSlots() == 9 && contents.getStackInSlot(0).getCount() == 3 && contents.getStackInSlot(2).is(Items.DIAMOND), "Create reads the test package differently");
        System.out.println("[ContactQuests] Tested with Create " + version);
        helper.succeed();
    }

    @GameTest(templateNamespace = ContactQuestsTestMod.MOD_ID, template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void createBeltFeedsDispatcher(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var iron = bench.task(Items.IRON_INGOT, 10);
        var gold = bench.task(Items.GOLD_INGOT, 8);
        bench.wraps(8, 8, 0);
        BlockPos funnel = bench.machine.getBlockPos().east(), end = funnel.below(), start = end.east(3);
        belt(bench.level, start, end, Direction.WEST);
        put(bench.level, funnel, "andesite_belt_funnel", "facing", "east");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(speed(bench.level, start) != 0 && handler(bench.level, start) != null, "The belt is not running"))
                .thenExecute(() -> helper.assertTrue(handler(bench.level, start).insertItem(0, new ItemStack(Items.IRON_INGOT, 10), false).isEmpty(), "The belt refused the goods"))
                .thenWaitUntil(() -> helper.assertTrue(bench.progress(iron) == 10, "Loose goods have not been mailed yet: " + bench.run() + " " + bench.get(0)))
                .thenExecute(() -> helper.assertTrue(handler(bench.level, start).insertItem(0, pack(bench.npc, new ItemStack(Items.GOLD_INGOT, 8)), false).isEmpty(), "The belt refused the package"))
                .thenWaitUntil(() -> helper.assertTrue(bench.progress(gold) == 8, "The package has not been mailed yet: " + bench.run() + " " + bench.get(15)))
                .thenExecute(() -> helper.assertTrue(bench.wrapsLeft(6, 8, 0), "Two single stacks should use two envelopes"))
                .thenSucceed();
    }

    @GameTest(templateNamespace = ContactQuestsTestMod.MOD_ID, template = EMPTY, batch = BATCH, timeoutTicks = 900)
    public static void createBeltCarriesCollectedGoods(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        BlockPos mailbox = helper.absolutePos(new BlockPos(5, 3, 4)), collector = mailbox.east(), funnel = collector.east(), start = funnel.below(), end = start.east(3);
        collector(bench, mailbox, collector, new ItemStack(Items.DIAMOND, 20), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.ENDER_PEARL, 16));
        belt(bench.level, start, end, Direction.EAST);
        put(bench.level, funnel, "brass_belt_funnel", "facing", "east", "shape", "pushing");
        put(bench.level, end.above(), "brass_belt_funnel", "facing", "west", "shape", "pulling");
        BlockPos barrel = end.above().east();
        bench.level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), 3);
        helper.succeedWhen(() -> {
            var stored = (Container) bench.level.getBlockEntity(barrel);
            helper.assertTrue(count(stored, Items.DIAMOND) == 20 && count(stored, Items.IRON_SWORD) == 2 && count(stored, Items.ENDER_PEARL) == 16,
                    "Still on the way: " + count(stored, Items.DIAMOND) + " diamonds, " + count(stored, Items.IRON_SWORD) + " swords, " + count(stored, Items.ENDER_PEARL) + " pearls");
        });
    }

    @GameTest(templateNamespace = ContactQuestsTestMod.MOD_ID, template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void createFunnelsServeBothMachines(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var level = bench.level;
        var iron = bench.task(Items.IRON_INGOT, 10);
        bench.wraps(4, 0, 0);
        BlockPos above = put(level, bench.machine.getBlockPos().above(), "andesite_funnel", "facing", "up", "extracting", "false");
        BlockPos mailbox = helper.absolutePos(new BlockPos(8, 5, 2)), collector = mailbox.east(), hopper = collector.below(2);
        level.setBlock(hopper, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
        put(level, collector.below(), "andesite_funnel", "facing", "down", "extracting", "true");
        collector(bench, mailbox, collector, new ItemStack(Items.DIAMOND, 4));
        // 漏斗要过一刻才准备好。
        helper.runAfterDelay(5, () -> level.addFreshEntity(new ItemEntity(level, above.getX() + 0.5, above.getY() + 0.9, above.getZ() + 0.5, new ItemStack(Items.IRON_INGOT, 10), 0, 0, 0)));
        helper.succeedWhen(() -> helper.assertTrue(bench.progress(iron) == 10 && count((Container) level.getBlockEntity(hopper), Items.DIAMOND) == 4,
                "Progress " + bench.progress(iron) + ", collected " + count((Container) level.getBlockEntity(hopper), Items.DIAMOND)));
    }

    @GameTest(templateNamespace = ContactQuestsTestMod.MOD_ID, template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void createPackagerMailsCollectedGoods(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var level = bench.level;
        var diamonds = bench.task(Items.DIAMOND, 5);
        var apples = bench.task(Items.APPLE, 2);
        bench.wraps(4, 4, 0);
        bench.machine.setRecipient("");
        BlockPos hopper = bench.machine.getBlockPos().above(), packager = hopper.above(), collector = packager.east();
        level.setBlock(hopper, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
        // 打包机背对着它要打包的容器。
        put(level, packager, "packager", "facing", "west");
        level.setBlock(packager.above(), Blocks.OAK_SIGN.defaultBlockState(), 18);
        var sign = (SignBlockEntity) level.getBlockEntity(packager.above());
        sign.setText(sign.getFrontText().setMessage(0, Component.literal(bench.npc)), true);
        collector(bench, collector.east(), collector, new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.APPLE, 2));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(count(((MailCollectorBlockEntity) level.getBlockEntity(collector)).getInventory(), Items.DIAMOND) == 5, "The collector has not opened the mail"))
                .thenExecute(() -> level.setBlock(packager.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3))
                .thenWaitUntil(() -> helper.assertTrue(bench.progress(diamonds) == 5 && bench.progress(apples) == 2, "The package has not been mailed yet: "
                        + bench.run() + " " + bench.get(15) + " " + level.getBlockState(packager)))
                .thenSucceed();
    }

    @GameTest(templateNamespace = ContactQuestsTestMod.MOD_ID, template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void createPackagerUnpacksIntoDispatcher(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var copper = bench.task(Items.COPPER_INGOT, 6);
        bench.wraps(4, 4, 0);
        BlockPos packager = put(bench.level, bench.machine.getBlockPos().east(), "packager", "facing", "east");
        helper.startSequence().thenIdle(5).thenExecute(() -> {
                    ItemStack mixed = pack("Elsewhere", new ItemStack(Items.COPPER_INGOT, 6), new ItemStack(Items.DIRT, 6));
                    helper.assertTrue(handler(bench.level, packager).insertItem(0, mixed, false).getCount() == 1 && bench.get(0).isEmpty(), "A package with useless goods was opened");
                    helper.assertTrue(handler(bench.level, packager).insertItem(0, pack("Elsewhere", new ItemStack(Items.COPPER_INGOT, 6)), false).isEmpty(), "A useful package was refused");
                }).thenWaitUntil(() -> helper.assertTrue(bench.progress(copper) == 6, "The goods have not been mailed yet: " + bench.run()))
                .thenSucceed();
    }

    @GameTest(templateNamespace = ContactQuestsTestMod.MOD_ID, template = EMPTY, batch = BATCH, timeoutTicks = 600)
    public static void createFrogportDeliversToDispatcher(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var level = bench.level;
        var emeralds = bench.task(Items.EMERALD, 12);
        bench.wraps(4, 4, 0);
        BlockPos port = put(level, bench.machine.getBlockPos().above(), "package_frogport"), conveyor = put(level, port.offset(3, 1, 0), "chain_conveyor");
        put(level, conveyor.below(), "creative_motor", "facing", "up");
        // 和玩家用蛙口点传送机一样：记下目标和收件地址。
        var frogport = level.getBlockEntity(port);
        Object target = Class.forName("com.simibubi.create.content.logistics.packagePort.PackagePortTarget$ChainConveyorFrogportTarget")
                .getConstructor(BlockPos.class, float.class, BlockPos.class, boolean.class).newInstance(conveyor.subtract(port), 0f, null, false);
        frogport.getClass().getField("target").set(frogport, target);
        frogport.getClass().getField("addressFilter").set(frogport, bench.npc);
        var packageType = Class.forName("com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorPackage");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(speed(level, conveyor) != 0, "The conveyor is not running"))
                .thenIdle(40)
                .thenExecute(() -> {
                    try {
                        var chain = level.getBlockEntity(conveyor);
                        for (ItemStack box : List.of(pack(bench.npc, new ItemStack(Items.EMERALD, 5)), pack(bench.npc, new ItemStack(Items.EMERALD, 7)))) {
                            chain.getClass().getMethod("addLoopingPackage", packageType).invoke(chain, packageType.getConstructor(float.class, ItemStack.class).newInstance(90f, box));
                        }
                    } catch (ReflectiveOperationException error) {
                        throw new IllegalStateException(error);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(bench.progress(emeralds) == 12, "The packages have not been mailed yet: " + bench.progress(emeralds) + " " + bench.run() + " " + bench.get(15)))
                .thenSucceed();
    }
}
