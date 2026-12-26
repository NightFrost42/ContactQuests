package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.QuestKeys;
import com.creeperyang.contactquests.config.NpcConfigManager;
import com.creeperyang.contactquests.machine.DispatchStrategy;
import com.creeperyang.contactquests.machine.MailCollectorBlockEntity;
import com.creeperyang.contactquests.machine.MailDispatcherBlockEntity;
import com.creeperyang.contactquests.registry.ModMachines;
import com.flechazo.contact.common.registry.BlockRegistry;
import com.flechazo.contact.common.registry.ItemRegistry;
import com.flechazo.contact.platform.PlatformHelper;
import com.google.gson.JsonObject;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

/** 取件台和寄件台的界面测试与重启测试在服务端的部分。由命令调用，所以单机和独立服务器都能用。 */
final class ContactQuestsMachineFixtures {
    static final String ROOT = "cqtest:machines", FIRST = "CQMachineSmith", SECOND = "CQMachineHunter";
    /** 其他测试任务都不要的两种物品，免得装了派件升级后寄给它们。 */
    static final net.minecraft.world.item.Item FIRST_GOODS = Items.DISC_FRAGMENT_5, SECOND_GOODS = Items.TURTLE_SCUTE;
    private static final int ENVELOPES = 12, PAPER = 13, UPGRADE = 16;
    private static final List<ItemStack> inventory = new ArrayList<>();
    private static BlockPos postbox;

    private ContactQuestsMachineFixtures() {}

    static void run(ServerPlayer player, String phase) {
        try {
            switch (phase) {
                case "prepare" -> prepare(player);
                case "collector" -> collector(player);
                case "take" -> take(player);
                case "verify" -> verify(player);
                default -> throw new IllegalArgumentException(phase);
            }
        } catch (Exception error) {
            ContactQuestsTestServerController.recordCase("server.machines.ui_roundtrip", false, phase + ": " + error);
        }
    }

    /** 邮筒，紧挨着它东边的寄件台，再往东的取件台。都放在玩家上方的空中。 */
    static BlockPos build(ServerPlayer player) {
        var level = player.serverLevel();
        BlockPos lower = player.blockPosition().offset(-2, 3, -2);
        var state = BlockRegistry.RED_POSTBOX.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, net.minecraft.core.Direction.SOUTH);
        level.setBlock(lower, state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER), 18);
        level.setBlock(lower.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 18);
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayer(player).orElseThrow().getId();
        ContactQuestsMailMachineGameTests.place(level, lower.east(), ModMachines.INSTANCE.getDISPATCHER().get(), team, player.getUUID());
        ContactQuestsMailMachineGameTests.place(level, lower.east(2), ModMachines.INSTANCE.getCOLLECTOR().get(), team, player.getUUID());
        for (BlockPos pos : List.of(lower.east(), lower.east(2))) {
            level.setBlock(pos, level.getBlockState(pos).setValue(BlockStateProperties.HORIZONTAL_FACING, net.minecraft.core.Direction.SOUTH), 18);
        }
        return lower;
    }

    static void clear(ServerLevel level, BlockPos lower) {
        for (BlockPos pos : List.of(lower.east(), lower.east(2))) {
            if (level.getBlockEntity(pos) instanceof com.creeperyang.contactquests.machine.MailMachineBlockEntity machine) machine.getInventory().clearContent();
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
        }
        level.setBlock(lower.above(), Blocks.AIR.defaultBlockState(), 18);
        level.setBlock(lower, Blocks.AIR.defaultBlockState(), 18);
    }

    private static net.minecraft.world.phys.Vec3 before;

    /** 给截图搭一个台子：邮筒、上面有漏斗的寄件台、取件台和邮箱，玩家站在前面看着它们。[show] 为 false 时拆掉并送玩家回去。 */
    static void scene(ServerPlayer player, BlockPos lower, boolean show) {
        var level = player.serverLevel();
        for (BlockPos pos : BlockPos.betweenClosed(lower.offset(-3, -1, -3), lower.offset(6, -1, 5))) {
            level.setBlock(pos, (show ? Blocks.SPRUCE_PLANKS : Blocks.AIR).defaultBlockState(), 18);
        }
        for (BlockPos pos : BlockPos.betweenClosed(lower.offset(-3, 0, -3), lower.offset(6, 3, -3))) {
            level.setBlock(pos, (show ? Blocks.STONE_BRICKS : Blocks.AIR).defaultBlockState(), 18);
        }
        level.setBlock(lower.east().above(), (show ? Blocks.HOPPER : Blocks.AIR).defaultBlockState(), 18);
        if (show) {
            before = player.position();
            player.teleportTo(level, lower.getX() + 2, lower.getY(), lower.getZ() + 3.6, 180, 18);
        } else player.teleportTo(level, before.x, before.y, before.z, 0, 0);
    }

    private static net.minecraft.core.GlobalPos mailbox;
    private static final List<ItemStack> letters = new ArrayList<>();
    private static final String OWN = "CQFixtureMail";

    /** 在取件台东边放一个这支队伍的邮箱，里面只有装着 [goods] 的包裹。拆掉时把原来的邮箱绑回去，原来的信也放回去。 */
    static void mailbox(ServerPlayer player, BlockPos lower, boolean show, ItemStack... goods) {
        var level = player.serverLevel();
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayer(player).orElseThrow().getId();
        var contents = PlatformHelper.getMailboxContents(team);
        if (show) {
            for (int slot = 0; slot < contents.getContainerSize(); slot++) {
                letters.add(contents.getItem(slot));
                contents.setItem(slot, ItemStack.EMPTY);
            }
            if (goods.length > 0) {
                var mail = ContactQuestsMailMachineGameTests.mail(ItemRegistry.PARCEL.get(), goods);
                CustomData.update(DataComponents.CUSTOM_DATA, mail, data -> data.putBoolean(OWN, true));
                contents.setItem(0, mail);
            }
        } else {
            for (int slot = 0; slot < contents.getContainerSize(); slot++) {
                if (contents.getItem(slot).getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains(OWN)) contents.setItem(slot, ItemStack.EMPTY);
            }
            letters.stream().filter(mail -> !mail.isEmpty()).forEach(mail -> PlatformHelper.addMailboxContents(team, mail));
            letters.clear();
        }
        var state = BlockRegistry.GREEN_MAILBOX.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, net.minecraft.core.Direction.SOUTH);
        var half = com.flechazo.contact.common.block.MailboxBlock.HALF;
        BlockPos pos = lower.east(3);
        level.setBlock(pos, show ? state.setValue(half, DoubleBlockHalf.LOWER) : Blocks.AIR.defaultBlockState(), 18);
        level.setBlock(pos.above(), show ? state.setValue(half, DoubleBlockHalf.UPPER) : Blocks.AIR.defaultBlockState(), 18);
        if (show) {
            mailbox = PlatformHelper.getMailboxPos(team);
            PlatformHelper.setMailboxData(team, level.dimension(), pos.above());
            com.flechazo.contact.common.handler.MailboxManager.updateState(level, pos.above());
        } else {
            if (mailbox != null) PlatformHelper.setMailboxData(team, mailbox.dimension(), mailbox.pos());
            else if (PlatformHelper.getMailboxPos(team) != null) PlatformHelper.removeMailboxData(PlatformHelper.getMailboxPos(team));
            mailbox = null;
        }
    }

    static MailDispatcherBlockEntity dispatcher(ServerLevel level, BlockPos lower) { return (MailDispatcherBlockEntity) level.getBlockEntity(lower.east()); }
    static MailCollectorBlockEntity collector(ServerLevel level, BlockPos lower) { return (MailCollectorBlockEntity) level.getBlockEntity(lower.east(2)); }

    private static Map<String, Object> quest(String name, String npc, String item, int count) {
        return Map.of("title", "Machine " + name, "tasks", List.of(
                Map.of("type", "parcel", "npc", npc, "item", item, "count", count, "key", ROOT + "/" + name + "/task")));
    }

    private static void prepare(ServerPlayer player) {
        for (String npc : List.of(FIRST, SECOND)) NpcConfigManager.INSTANCE.getNpcData(npc).setDeliveryTime(0);
        QuestGraphBatch.Companion.run(player.serverLevel(), false, batch -> {
            batch.chapter(ROOT, Map.of("title", "Machines"));
            batch.quest(ROOT, ROOT + "/first", quest("first", FIRST, "minecraft:disc_fragment_5", 20));
            batch.quest(ROOT, ROOT + "/second", quest("second", SECOND, "minecraft:turtle_scute", 8));
            return kotlin.Unit.INSTANCE;
        });
        var items = player.getInventory().items;
        inventory.clear();
        for (int i = 0; i < items.size(); i++) {
            inventory.add(items.get(i).copy());
            items.set(i, ItemStack.EMPTY);
        }
        int slot = 9;
        for (var stack : List.of(new ItemStack(ItemRegistry.ENVELOPE.get(), 2), new ItemStack(ItemRegistry.WRAPPING_PAPER.get(), 2), new ItemStack(FIRST_GOODS, 20),
                new ItemStack(SECOND_GOODS, 5), new ItemStack(SECOND_GOODS, 3), new ItemStack(ModMachines.INSTANCE.getDISPATCH_UPGRADE().get()))) {
            items.set(slot++, stack);
        }
        player.inventoryMenu.broadcastFullState();
        postbox = build(player);
        dispatcher(player.serverLevel(), postbox).use(player);
    }

    private static int taken;

    private static void collector(ServerPlayer player) {
        mailbox(player, postbox, true, new ItemStack(Items.GOLD_NUGGET, 5));
        player.getInventory().setItem(9, new ItemStack(Items.GOLD_NUGGET, 3));
        taken = 0;
        collector(player.serverLevel(), postbox).use(player);
    }

    /** 界面开着时，机器从下面取走五个里的四个。 */
    private static void take(ServerPlayer player) {
        var handler = ContactQuestsMailMachineGameTests.handler(player.serverLevel(), postbox.east(2));
        taken = handler.extractItem(0, 4, false).getCount();
    }

    private static void verify(ServerPlayer player) throws Exception {
        var level = player.serverLevel();
        var file = ServerQuestFile.INSTANCE;
        var data = file.getOrCreateTeamData(player);
        var machine = dispatcher(level, postbox);
        var goods = machine.getInventory();
        long first = data.getProgress(file.getTask(id("first"))), second = data.getProgress(file.getTask(id("second")));
        boolean ok = first == 20 && second == 8 && machine.getStrategy() == DispatchStrategy.ROTATE && machine.getOnlyComplete()
                && machine.getRecipient().equals(FIRST) && MailDispatcherBlockEntity.Companion.isUpgraded(goods)
                && goods.getItem(ENVELOPES).isEmpty() && goods.getItem(PAPER).getCount() == 2
                && taken == 4 && ContactQuestsMailMachineGameTests.waiting(level, postbox.east(2), Items.GOLD_NUGGET) == 1;
        String detail = "progress " + first + "/20 and " + second + "/8, strategy " + machine.getStrategy() + ", only whole tasks " + machine.getOnlyComplete()
                + ", recipient " + machine.getRecipient() + ", envelopes " + goods.getItem(ENVELOPES).getCount() + ", paper " + goods.getItem(PAPER).getCount()
                + ", taken by the machine " + taken;
        clear(level, postbox);
        mailbox(player, postbox, false);
        QuestGraphBatch.Companion.run(level, false, batch -> {
            batch.remove(ROOT);
            return kotlin.Unit.INSTANCE;
        });
        for (int i = 0; i < inventory.size(); i++) player.getInventory().setItem(i, inventory.get(i));
        player.inventoryMenu.broadcastFullState();
        ContactQuestsTestServerController.recordCase("server.machines.ui_roundtrip", ok, "Clicks in the real screen reached the dispatcher: " + detail);
    }

    private static long id(String name) { return QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, ROOT + "/" + name + "/task"); }

    // ---------- 重启 ----------

    /** 放两台装着东西、旁边没有邮筒和邮箱的机器，把它们此刻的全部数据记进 [snapshot]。 */
    static void seed(ServerPlayer player, UUID team, long task, JsonObject snapshot) throws Exception {
        var level = player.serverLevel();
        BlockPos pos = player.blockPosition().offset(3, 5, 7);
        MailDispatcherBlockEntity dispatcher = ContactQuestsMailMachineGameTests.place(level, pos, ModMachines.INSTANCE.getDISPATCHER().get(), team, player.getUUID());
        var goods = dispatcher.getInventory();
        goods.setItem(UPGRADE, new ItemStack(ModMachines.INSTANCE.getDISPATCH_UPGRADE().get()));
        int slot = 0;
        for (var item : List.of(Items.COAL, Items.IRON_INGOT, Items.GOLD_INGOT, Items.EMERALD, Items.LAPIS_LAZULI, Items.REDSTONE)) goods.setItem(slot++, new ItemStack(item, 7 * slot));
        goods.setItem(11, new ItemStack(Items.IRON_SWORD));
        goods.setItem(ENVELOPES, new ItemStack(ItemRegistry.ENVELOPE.get(), 9));
        goods.setItem(PAPER, new ItemStack(ItemRegistry.WRAPPING_PAPER.get(), 33));
        goods.setItem(15, ContactQuestsMailDispatcherGameTests.pack("CQPersistentNpc", new ItemStack(Items.DIAMOND, 3)));
        dispatcher.setRecipient("CQPersistentNpc");
        dispatcher.setStrategy(DispatchStrategy.ROTATE, true);
        var last = MailDispatcherBlockEntity.class.getDeclaredField("lastTask");
        last.setAccessible(true);
        last.setLong(dispatcher, task);
        MailCollectorBlockEntity collector = ContactQuestsMailMachineGameTests.place(level, pos.east(3), ModMachines.INSTANCE.getCOLLECTOR().get(), team, player.getUUID());
        snapshot.addProperty("machinePos", pos.asLong());
        snapshot.addProperty("dispatcher", dispatcher.saveWithFullMetadata(level.registryAccess()).toString());
        snapshot.addProperty("collector", collector.saveWithFullMetadata(level.registryAccess()).toString());
    }

    static void restored(ServerPlayer player, JsonObject snapshot) throws Exception {
        var level = player.serverLevel();
        BlockPos pos = BlockPos.of(snapshot.get("machinePos").getAsLong());
        var dispatcher = (MailDispatcherBlockEntity) level.getBlockEntity(pos);
        var collector = (MailCollectorBlockEntity) level.getBlockEntity(pos.east(3));
        var team = UUID.fromString(snapshot.get("team").getAsString());
        boolean settings = team.equals(dispatcher.getTeam()) && team.equals(collector.getTeam()) && dispatcher.getStrategy() == DispatchStrategy.ROTATE
                && dispatcher.getOnlyComplete() && dispatcher.getRecipient().equals("CQPersistentNpc");
        // 逐项比较全部存档数据：绑定、缓冲、材料、升级、策略、轮流位置，一件不多一件不少。
        boolean exact = TagParser.parseTag(snapshot.get("dispatcher").getAsString()).equals(dispatcher.saveWithFullMetadata(level.registryAccess()))
                && TagParser.parseTag(snapshot.get("collector").getAsString()).equals(collector.saveWithFullMetadata(level.registryAccess()));
        ContactQuestsTestServerController.recordCase("server.persistence.machines", settings && exact,
                "A new process read both machines: settings " + settings + ", identical data " + exact + ", " + dispatcher.saveWithFullMetadata(level.registryAccess()));
    }
}
