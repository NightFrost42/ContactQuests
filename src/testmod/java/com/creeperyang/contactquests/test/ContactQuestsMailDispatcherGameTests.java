package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData;
import com.creeperyang.contactquests.config.ContactConfig;
import com.creeperyang.contactquests.config.NpcConfigManager;
import com.creeperyang.contactquests.data.DataManager;
import com.creeperyang.contactquests.data.TaskDeliverySavedData;
import com.creeperyang.contactquests.llm.NpcLlmConfig;
import com.creeperyang.contactquests.machine.MachineState;
import com.creeperyang.contactquests.machine.MailDispatcherBlockEntity;
import com.creeperyang.contactquests.quest.task.ContactTask;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.creeperyang.contactquests.quest.task.RedPacketTask;
import com.creeperyang.contactquests.registry.ModMachines;
import com.flechazo.contact.common.component.ContactDataComponents;
import com.flechazo.contact.common.registry.BlockRegistry;
import com.flechazo.contact.common.registry.ItemRegistry;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.party;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.player;
import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.quest;
import static com.creeperyang.contactquests.test.ContactQuestsMailMachineGameTests.count;
import static com.creeperyang.contactquests.test.ContactQuestsMailMachineGameTests.mail;
import static com.creeperyang.contactquests.test.ContactQuestsMailMachineGameTests.place;

/** 寄件台。寄件人都不在线，和服务器上没有人时一样。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsMailDispatcherGameTests {
    static final int ENVELOPES = 12, PAPER = 13, ENDER = 14, PARCEL = 15;

    private ContactQuestsMailDispatcherGameTests() {}

    /** 一支队伍、一个收件人，和一台贴着邮筒的寄件台。 */
    static final class Bench {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer owner;
        final UUID team;
        final String key = "d" + UUID.randomUUID().toString().substring(0, 8), npc = "CQDispatch_" + key;
        final Quest quest;
        final MailDispatcherBlockEntity machine;

        Bench(GameTestHelper helper) throws Exception {
            this.helper = helper;
            level = helper.getLevel();
            owner = player(level);
            team = party(owner).getId();
            quest = quest(level, key);
            machine = place(level, postbox(helper).east(), ModMachines.INSTANCE.getDISPATCHER().get(), team, null);
            machine.setRecipient(npc);
        }

        static BlockPos postbox(GameTestHelper helper) {
            BlockPos lower = helper.absolutePos(new BlockPos(1, 2, 2));
            var state = BlockRegistry.RED_POSTBOX.get().defaultBlockState();
            helper.getLevel().setBlock(lower, state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER), 18);
            helper.getLevel().setBlock(lower.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 18);
            return lower;
        }

        ParcelTask task(Item item, int count) { return task(quest, npc, item, count); }

        ParcelTask task(Quest quest, String to, Item item, int count) {
            ParcelTask task = new ParcelTask(ServerQuestFile.INSTANCE.newID(), quest).setStackAndCount(new ItemStack(item), count);
            add(task, to);
            return task;
        }

        void add(ContactTask task, String to) {
            task.setTargetAddressee(to);
            task.getQuest().addTask(task);
            ContactQuestsTestUtil.refreshIndex(ServerQuestFile.INSTANCE);
            ServerQuestFile.INSTANCE.markDirty();
            DataManager.INSTANCE.ensureTargetsFresh();
            NpcConfigManager.INSTANCE.getNpcData(to).setDeliveryTime(0);
        }

        long progress(ContactTask task) { return ServerQuestFile.INSTANCE.getOrCreateTeamData(team).getProgress(task); }
        void set(int slot, ItemStack stack) { machine.getInventory().setItem(slot, stack); }
        ItemStack get(int slot) { return machine.getInventory().getItem(slot); }
        MachineState run() { return machine.run(level).getState(); }

        void wraps(int envelopes, int paper, int ender) {
            set(ENVELOPES, new ItemStack(ItemRegistry.ENVELOPE.get(), envelopes));
            set(PAPER, new ItemStack(ItemRegistry.WRAPPING_PAPER.get(), paper));
            set(ENDER, new ItemStack(ItemRegistry.ENDER_WRAPPING_PAPER.get(), ender));
        }

        boolean wrapsLeft(int envelopes, int paper, int ender) {
            return get(ENVELOPES).getCount() == envelopes && get(PAPER).getCount() == paper && get(ENDER).getCount() == ender;
        }

        IItemHandler handler() { return level.getCapability(Capabilities.ItemHandler.BLOCK, machine.getBlockPos(), Direction.UP); }

        /** 先试放再真放，返回放进去的数量，并确认试放没有多报。 */
        int insert(ItemStack stack) {
            ItemStack planned = stack.copy(), left = stack.copy();
            for (int slot = 0; slot < handler().getSlots(); slot++) planned = handler().insertItem(slot, planned, true);
            for (int slot = 0; slot < handler().getSlots(); slot++) left = handler().insertItem(slot, left, false);
            helper.assertTrue(planned.getCount() >= left.getCount(), "The dispatcher promised more room than it had for " + stack);
            return stack.getCount() - left.getCount();
        }

        /** 等寄件人上线后按寄错处理的邮件，每封是其中的物品。 */
        List<List<ItemStack>> returned() {
            var saved = KubeJSMailQueueSavedData.Companion.get(level).save(new CompoundTag(), level.registryAccess()).getList("PendingMails", Tag.TAG_COMPOUND);
            return saved.stream().map(CompoundTag.class::cast).filter(m -> m.getString("Recipient").equals(npc) && m.getUUID("PlayerUUID").equals(owner.getUUID()))
                    .map(m -> m.getList("Items", Tag.TAG_COMPOUND).stream().map(i -> ItemStack.parseOptional(level.registryAccess(), (CompoundTag) i)).toList()).toList();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> DataComponentType<T> create(String path) {
        return (DataComponentType<T>) BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("create", path)).orElseThrow();
    }

    /** 机械动力包裹。安装了机械动力时用它真正的包裹。 */
    static ItemStack pack(String address, ItemStack... items) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("create:cardboard_package_12x12")).orElse(Items.PAPER));
        stack.set(create("package_contents"), ItemContainerContents.fromItems(List.of(items)));
        if (address != null) stack.set(create("package_address"), address);
        return stack;
    }

    private static ItemStack[] nine(java.util.function.IntFunction<ItemStack> item) {
        return IntStream.range(0, 9).mapToObj(item).toArray(ItemStack[]::new);
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void packagesAreSplitIntoParcels(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        // 九格全满而且全都有用：两个包裹加一封信，正好用掉两张包装纸和一个信封。
        var diamonds = bench.task(Items.DIAMOND, 576);
        ItemStack full = pack(bench.npc, nine(i -> new ItemStack(Items.DIAMOND, 64)));
        full.set(DataComponents.CUSTOM_NAME, Component.literal("Keep me"));
        bench.wraps(0, 2, 0);
        helper.assertTrue(bench.insert(full) == 1 && bench.run() == MachineState.WRAPPING, "One missing wrapping was not reported");
        helper.assertTrue(ItemStack.matches(bench.get(PARCEL), full) && bench.wrapsLeft(0, 2, 0) && bench.progress(diamonds) == 0,
                "A package changed although it was not sent");
        bench.wraps(1, 2, 0);
        bench.run();
        helper.assertTrue(bench.progress(diamonds) == 576 && bench.machine.getInventory().isEmpty() && bench.returned().isEmpty(), "Nine full stacks were not delivered exactly");

        // 只有第 5～9 格有用：整箱寄出，前四格合成一封，只算寄错一次。
        var emeralds = bench.task(Items.EMERALD, 5);
        bench.wraps(0, 1, 2);
        bench.insert(pack(bench.npc.toUpperCase(java.util.Locale.ROOT), nine(i -> new ItemStack(i < 4 ? Items.COBBLESTONE : Items.EMERALD, i < 4 ? 64 : 1))));
        bench.run();
        helper.assertTrue(bench.progress(emeralds) == 5 && bench.wrapsLeft(0, 0, 0), "Useful goods behind useless ones were not delivered");
        helper.assertTrue(bench.returned().size() == 1 && bench.returned().getFirst().size() == 4
                && bench.returned().getFirst().stream().allMatch(s -> s.is(Items.COBBLESTONE) && s.getCount() == 64), "Useless goods were not returned once: " + bench.returned());

        // 九件不能堆叠的物品。
        var swords = bench.task(Items.IRON_SWORD, 9);
        bench.wraps(0, 3, 0);
        bench.insert(pack(bench.npc, nine(i -> new ItemStack(Items.IRON_SWORD))));
        bench.run();
        helper.assertTrue(bench.progress(swords) == 9 && bench.wrapsLeft(0, 0, 0), "Nine unstackable items were not delivered");

        // 需要的数量在第二个包裹里用完，多出来的三个合成一封。
        var gold = bench.task(Items.GOLD_INGOT, 6);
        bench.wraps(1, 2, 0);
        bench.insert(pack(bench.npc, nine(i -> new ItemStack(Items.GOLD_INGOT))));
        bench.run();
        helper.assertTrue(bench.progress(gold) == 6 && bench.returned().size() == 2
                && bench.returned().getLast().stream().mapToInt(ItemStack::getCount).sum() == 3, "The limit inside the second parcel was wrong: " + bench.returned());

        // 整箱都用不上时原样留着，地址和其他数据都不变。
        bench.wraps(9, 9, 9);
        ItemStack useless = pack(bench.npc, nine(i -> new ItemStack(Items.DIRT, i + 1)));
        useless.set(DataComponents.CUSTOM_NAME, Component.literal("Keep me"));
        bench.insert(useless);
        helper.assertTrue(bench.run() == MachineState.NOT_NEEDED && ItemStack.matches(bench.get(PARCEL), useless) && bench.wrapsLeft(9, 9, 9)
                && bench.returned().size() == 2, "A useless package was changed");
        helper.assertTrue(bench.insert(pack(bench.npc, new ItemStack(Items.DIRT))) == 0, "A second package was accepted while one was waiting");

        // 里面装着邮件或另一个包裹的不收，空的也不收。
        bench.set(PARCEL, ItemStack.EMPTY);
        for (ItemStack bad : List.of(pack(bench.npc, new ItemStack(Items.DIAMOND), mail(ItemRegistry.LETTER.get(), new ItemStack(Items.DIAMOND))),
                pack(bench.npc, pack("x", new ItemStack(Items.DIAMOND))), pack(bench.npc))) {
            helper.assertTrue(bench.insert(bad) == 0, "A package with mail inside was accepted");
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void looseGoodsAreSentAtTheRightMoment(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var diamonds = bench.task(Items.DIAMOND, 10);
        bench.wraps(4, 4, 4);
        // 只收任务还要的数量；凑齐就寄，单独一格用信封。
        helper.assertTrue(bench.insert(new ItemStack(Items.COBBLESTONE, 64)) == 0, "Useless goods were accepted");
        helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND, 4)) == 4 && bench.run() == MachineState.WAITING && bench.progress(diamonds) == 0, "Goods left too early");
        helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND, 64)) == 6, "More goods were accepted than the task needs");
        bench.run();
        helper.assertTrue(bench.progress(diamonds) == 10 && bench.wrapsLeft(3, 4, 4) && count(bench.machine.getInventory(), Items.DIAMOND) == 0, "Complete goods were not sent");

        // 四格都满时先寄一个包裹。
        var iron = bench.task(Items.IRON_INGOT, 300);
        for (int i = 0; i < 4; i++) helper.assertTrue(bench.insert(new ItemStack(Items.IRON_INGOT, 64)) == 64, "Not enough room for a full parcel");
        helper.assertTrue(bench.insert(new ItemStack(Items.IRON_INGOT, 64)) == 0, "Loose goods used the slots of the upgrade");
        bench.run();
        helper.assertTrue(bench.progress(iron) == 256 && bench.wrapsLeft(3, 3, 4), "A full parcel was not sent");

        // 红石信号由弱变强时立刻寄，一直亮着不会重复。
        helper.assertTrue(bench.insert(new ItemStack(Items.IRON_INGOT, 5)) == 5 && bench.run() == MachineState.WAITING, "Five of forty-four goods left early");
        BlockPos signal = bench.machine.getBlockPos().east();
        bench.level.setBlock(signal, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        bench.machine.serverTick(bench.level);
        helper.assertTrue(bench.progress(iron) == 261 && bench.wrapsLeft(2, 3, 4), "The redstone signal did not send the goods");
        bench.insert(new ItemStack(Items.IRON_INGOT, 5));
        bench.machine.serverTick(bench.level);
        helper.assertTrue(bench.run() == MachineState.WAITING && bench.progress(iron) == 261, "A steady signal kept sending");
        bench.level.removeBlock(signal, false);
        bench.set(0, ItemStack.EMPTY);

        // 材料先进材料格；材料格放满以后，任务要的正好是它时才算货物。
        bench.wraps(0, 0, 0);
        ItemStack paperStack = new ItemStack(ItemRegistry.WRAPPING_PAPER.get());
        int stack = paperStack.getMaxStackSize();
        helper.assertTrue(bench.insert(paperStack.copyWithCount(stack)) == stack && bench.get(PAPER).getCount() == stack, "Wrapping did not go to its own slot");
        helper.assertTrue(bench.insert(paperStack.copyWithCount(8)) == 0, "Spare wrapping was taken as goods");
        var paper = bench.task(ItemRegistry.WRAPPING_PAPER.get(), 8);
        helper.assertTrue(bench.insert(paperStack.copyWithCount(stack)) == Math.min(8, stack), "Wanted wrapping was not taken as goods");
        bench.run();
        helper.assertTrue(bench.progress(paper) == 8 && bench.get(PAPER).getCount() == stack - 1, "Wrapping could not be sent as goods");

        // 普通材料没有了才用末影包装纸；配置关闭时不消耗。
        var apples = bench.task(Items.APPLE, 1);
        bench.wraps(0, 0, 1);
        bench.insert(new ItemStack(Items.APPLE));
        bench.run();
        helper.assertTrue(bench.progress(apples) == 1 && bench.wrapsLeft(0, 0, 0), "Ender wrapping was not used as the last choice");
        var bread = bench.task(Items.BREAD, 2);
        bench.insert(new ItemStack(Items.BREAD, 2));
        helper.assertTrue(bench.run() == MachineState.WRAPPING && bench.progress(bread) == 0 && count(bench.machine.getInventory(), Items.BREAD) == 2, "Goods left without wrapping");
        ContactConfig.INSTANCE.getAutomationNeedsWrapping().set(false);
        try {
            bench.run();
            helper.assertTrue(bench.progress(bread) == 2, "Wrapping was still required after turning it off");
        } finally {
            ContactConfig.INSTANCE.getAutomationNeedsWrapping().set(true);
        }
        helper.assertTrue(bench.returned().isEmpty(), "Loose goods were sent although nobody needs them: " + bench.returned());
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void dispatcherExplainsWhyItWaits(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var task = bench.task(Items.DIAMOND, 3);
        bench.wraps(9, 9, 9);
        ItemStack goods = new ItemStack(Items.DIAMOND, 3);
        bench.set(0, goods.copy());
        bench.machine.setRecipient(" ");
        helper.assertTrue(bench.run() == MachineState.NO_RECIPIENT && bench.insert(goods) == 0, "Goods were accepted without a recipient");
        bench.machine.setRecipient("CQ nobody " + bench.key);
        helper.assertTrue(bench.run() == MachineState.UNKNOWN_RECIPIENT && bench.insert(goods) == 0, "An unknown recipient was accepted");
        bench.machine.setRecipient(bench.npc);
        var previous = NpcLlmConfig.INSTANCE.current();
        try {
            NpcLlmConfig.INSTANCE.configure(new NpcLlmConfig.Config(true, Map.of("mock", new NpcLlmConfig.Provider()),
                    Map.of(bench.npc, new NpcLlmConfig.Npc(true, "mock", "dispatcher fixture", "team"))));
            helper.assertTrue(bench.run() == MachineState.AI_RECIPIENT && bench.insert(goods) == 0, "Goods were mailed to an AI NPC");
        } finally {
            NpcLlmConfig.INSTANCE.configure(previous);
        }
        ContactConfig.INSTANCE.getMailAutomation().set(false);
        try {
            helper.assertTrue(bench.run() == MachineState.DISABLED && bench.insert(goods) == 0, "The server switch did not stop the dispatcher");
        } finally {
            ContactConfig.INSTANCE.getMailAutomation().set(true);
        }
        bench.machine.bind(null, null);
        helper.assertTrue(bench.run() == MachineState.UNBOUND && bench.insert(goods) == 0, "An unbound dispatcher worked");
        bench.machine.bind(bench.team, null);
        BlockPos postbox = bench.machine.getBlockPos().west();
        bench.level.setBlock(postbox, Blocks.AIR.defaultBlockState(), 18);
        bench.level.setBlock(postbox.above(), Blocks.AIR.defaultBlockState(), 18);
        helper.assertTrue(bench.run() == MachineState.NO_POSTBOX && bench.progress(task) == 0 && ItemStack.matches(bench.get(0), goods), "Goods left without a postbox");

        // 上半格旁边的邮筒也算。
        var state = BlockRegistry.GREEN_POSTBOX.get().defaultBlockState();
        bench.level.setBlock(postbox, state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 18);
        bench.run();
        helper.assertTrue(bench.progress(task) == 3 && bench.get(0).isEmpty(), "The upper half of a postbox was not found");
        helper.assertTrue(bench.insert(goods) == 0, "Goods were accepted after the task was finished");
        bench.set(0, goods.copy());
        helper.assertTrue(bench.run() == MachineState.NOT_NEEDED && ItemStack.matches(bench.get(0), goods), "Spare goods were sent");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void sealedMailNeedsNoWrapping(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var diamonds = bench.task(Items.DIAMOND, 5);
        RedPacketTask packet = new RedPacketTask(ServerQuestFile.INSTANCE.newID(), bench.quest);
        packet.setItemStack(new ItemStack(Items.GOLD_NUGGET));
        packet.setCount(9);
        bench.add(packet, bench.npc);

        helper.assertTrue(bench.insert(mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.DIAMOND, 7))) == 1, "A sealed parcel was refused");
        bench.run();
        helper.assertTrue(bench.progress(diamonds) == 5 && bench.returned().size() == 1 && bench.returned().getFirst().getFirst().getCount() == 2,
                "A sealed parcel was not delivered like one sent by hand");
        helper.assertTrue(bench.insert(mail(ItemRegistry.RED_PACKET.get(), new ItemStack(Items.GOLD_NUGGET, 9))) == 1, "A red packet was refused");
        bench.run();
        helper.assertTrue(bench.progress(packet) == 9 && bench.get(PARCEL).isEmpty(), "A red packet was not delivered");

        // 寄过的、空的邮件，以及自选奖励卡都不寄。
        ItemStack used = mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.DIAMOND));
        used.set(ContactDataComponents.POSTCARD_SENDER.get(), "Someone");
        helper.assertTrue(bench.insert(used) == 0 && bench.insert(new ItemStack(ItemRegistry.PARCEL.get())) == 0, "Used or empty mail was accepted");
        ItemStack choice = mail(ItemRegistry.PARCEL.get(), new ItemStack(Items.DIAMOND));
        CompoundTag data = new CompoundTag();
        data.put("ContactQuestsChoice", new CompoundTag());
        choice.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(data));
        bench.set(PARCEL, choice.copy());
        helper.assertTrue(bench.run() == MachineState.BY_HAND && ItemStack.matches(bench.get(PARCEL), choice), "A reward choice was mailed");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void travellingGoodsAreCounted(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var diamonds = bench.task(Items.DIAMOND, 100);
        NpcConfigManager.INSTANCE.getNpcData(bench.npc).setDeliveryTime(12000);
        bench.wraps(3, 3, 0);
        var queue = TaskDeliverySavedData.Companion.get(bench.level);
        bench.insert(pack(bench.npc, new ItemStack(Items.DIAMOND, 64)));
        bench.run();
        helper.assertTrue(bench.progress(diamonds) == 0 && queue.getPendingAmount(bench.team, diamonds.id) == 64, "The goods are not on their way");
        // 路上的已经算数，只再收差的 36 个。存盘再读回后也一样。
        helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND, 20)) == 20, "Goods for the rest of the task were refused");
        var saved = bench.machine.saveWithFullMetadata(bench.level.registryAccess());
        bench.level.removeBlockEntity(bench.machine.getBlockPos());
        var restored = (MailDispatcherBlockEntity) BlockEntity.loadStatic(bench.machine.getBlockPos(), bench.machine.getBlockState(), saved, bench.level.registryAccess());
        bench.level.setBlockEntity(restored);
        helper.assertTrue(restored.getRecipient().equals(bench.npc) && bench.team.equals(restored.getTeam()) && count(restored.getInventory(), Items.DIAMOND) == 20
                && restored.getInventory().getItem(PAPER).getCount() == 3, "The dispatcher lost its contents after a restart");
        int accepted = 0;
        for (int slot = 0; slot < bench.handler().getSlots(); slot++) {
            accepted += 64 - bench.handler().insertItem(slot, new ItemStack(Items.DIAMOND, 64), false).getCount();
        }
        restored.run(bench.level);
        helper.assertTrue(accepted == 16 && queue.getPendingAmount(bench.team, diamonds.id) == 100 && count(restored.getInventory(), Items.DIAMOND) == 0,
                "Goods already travelling were forgotten: " + accepted);
        helper.assertTrue(restored.run(bench.level).getState() == MachineState.NOT_NEEDED && bench.returned().isEmpty(), "A finished task still asked for goods");
        var parcels = queue.save(new CompoundTag(), bench.level.registryAccess()).getList("PendingParcels", Tag.TAG_COMPOUND);
        helper.assertTrue(parcels.stream().map(CompoundTag.class::cast).filter(p -> p.getLong("taskId") == diamonds.id).allMatch(p -> p.getBoolean("quiet")),
                "Automatic mail would announce itself in chat");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 300)
    public static void hopperFeedsDispatcher(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        var diamonds = bench.task(Items.DIAMOND, 3);
        bench.wraps(1, 0, 0);
        BlockPos hopper = bench.machine.getBlockPos().above();
        bench.level.setBlock(hopper, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
        var chest = (Container) bench.level.getBlockEntity(hopper);
        chest.setItem(0, new ItemStack(Items.DIRT, 5));
        chest.setItem(1, new ItemStack(Items.DIAMOND, 5));
        helper.succeedWhen(() -> helper.assertTrue(bench.progress(diamonds) == 3 && bench.machine.getInventory().isEmpty()
                && count(chest, Items.DIAMOND) == 2 && count(chest, Items.DIRT) == 5, "The hopper has not delivered the goods yet"));
    }
}
