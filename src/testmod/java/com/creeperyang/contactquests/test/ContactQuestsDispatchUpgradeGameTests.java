package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.config.NpcConfigManager;
import com.creeperyang.contactquests.data.DataManager;
import com.creeperyang.contactquests.data.TaskDeliverySavedData;
import com.creeperyang.contactquests.llm.NpcLlmConfig;
import com.creeperyang.contactquests.machine.DispatchStrategy;
import com.creeperyang.contactquests.machine.MachineState;
import com.creeperyang.contactquests.machine.MailDispatcherBlockEntity;
import com.creeperyang.contactquests.compat.kubejs.QuestGraphApi;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.creeperyang.contactquests.registry.ModMachines;
import com.creeperyang.contactquests.test.ContactQuestsMailDispatcherGameTests.Bench;
import com.mojang.logging.LogUtils;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static com.creeperyang.contactquests.test.ContactQuestsMailDispatcherGameTests.PARCEL;
import static com.creeperyang.contactquests.test.ContactQuestsMailDispatcherGameTests.pack;
import static com.creeperyang.contactquests.test.ContactQuestsMailMachineGameTests.count;

/** 派件升级：替队伍挑任务寄件。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsDispatchUpgradeGameTests {
    private static final int UPGRADE = 16;

    private ContactQuestsDispatchUpgradeGameTests() {}

    /** 装好升级的寄件台，没有设收件人。 */
    static Bench upgraded(GameTestHelper helper) throws Exception {
        Bench bench = new Bench(helper);
        bench.machine.setRecipient("");
        bench.set(UPGRADE, new ItemStack(ModMachines.INSTANCE.getDISPATCH_UPGRADE().get()));
        bench.wraps(64, 64, 0);
        return bench;
    }

    private static Quest quest(Bench bench, String name) {
        return QuestGraphApi.INSTANCE.createQuest(bench.level, bench.quest.getChapter().getCodeString(), "cqtest:" + bench.key + "/" + name, name);
    }

    /** 测试共用一个任务文件，这里只留下本测试的任务，免得挑到别的测试的任务。 */
    private static void isolate(Bench bench) {
        DataManager.INSTANCE.invalidateTargets();
        DataManager.INSTANCE.ensureTargetsFresh();
        DataManager.INSTANCE.getParcelTasks().values().removeIf(task -> task.getQuest().getChapter() != bench.quest.getChapter());
    }

    private static TeamData data(Bench bench) { return ServerQuestFile.INSTANCE.getOrCreateTeamData(bench.team); }

    private static void strategy(Bench bench, DispatchStrategy strategy) { bench.machine.setStrategy(strategy, false); }

    /** 发一次红石信号。 */
    private static void pulse(Bench bench) {
        bench.machine.signal(false);
        bench.machine.signal(true);
        bench.machine.serverTick(bench.level);
    }

    private static boolean noted(Bench bench, String note) {
        return bench.machine.run(bench.level).getNotes().stream().anyMatch(n -> n.toString().contains("machine.note." + note));
    }

    private static MailDispatcherBlockEntity reload(Bench bench) {
        CompoundTag saved = bench.machine.saveWithFullMetadata(bench.level.registryAccess());
        return (MailDispatcherBlockEntity) BlockEntity.loadStatic(bench.machine.getBlockPos(), bench.machine.getBlockState(), saved, bench.level.registryAccess());
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void strategiesChooseInTheirOrder(GameTestHelper helper) throws Exception {
        Bench bench = upgraded(helper);
        Quest second = quest(bench, "second"), third = quest(bench, "third");
        // 任务书的顺序是 a、b、c；c 已经完成一半，差得最少。
        ParcelTask a = bench.task(bench.quest, bench.npc + "a", Items.DIAMOND, 100);
        ParcelTask b = bench.task(second, bench.npc + "b", Items.DIAMOND, 60);
        ParcelTask c = bench.task(third, bench.npc + "c", Items.DIAMOND, 10);
        isolate(bench);
        data(bench).setProgress(c, 5);
        try {
            strategy(bench, DispatchStrategy.BOOK);
            helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND, 7)) == 7 && bench.run() == MachineState.WAITING && bench.machine.run(bench.level).getQuest() == bench.quest.id,
                    "The first task did not wait for its goods");
            pulse(bench);
            helper.assertTrue(bench.progress(a) == 7 && bench.progress(b) == 0 && bench.progress(c) == 5, "Quest book order was not used");

            strategy(bench, DispatchStrategy.FASTEST);
            bench.insert(new ItemStack(Items.DIAMOND, 7));
            bench.run();
            helper.assertTrue(bench.progress(c) == 10 && bench.progress(a) == 7 && count(bench.machine.getInventory(), Items.DIAMOND) == 2, "The task closest to its end was not first");
            // 剩余占比：a 差 93%，b 差 100%，所以轮到 a。
            pulse(bench);
            helper.assertTrue(bench.progress(a) == 9 && bench.progress(b) == 0, "The remaining share was not compared");

            // 轮流：上一次寄给 a，接着是 b，然后回到 a。存盘再读回也不会从头开始。
            strategy(bench, DispatchStrategy.ROTATE);
            bench.set(0, new ItemStack(Items.DIAMOND, 3));
            pulse(bench);
            helper.assertTrue(bench.progress(b) == 3 && bench.progress(a) == 9, "The next task was skipped");
            var restored = reload(bench);
            helper.assertTrue(restored.getStrategy() == DispatchStrategy.ROTATE, "The strategy was not saved");
            restored.setLevel(bench.level);
            restored.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
            restored.signal(false);
            restored.signal(true);
            restored.serverTick(bench.level);
            helper.assertTrue(bench.progress(a) == 12 && bench.progress(b) == 3, "The rotation started again after a restart");

            // 只寄置顶：没有置顶时什么都不收，置顶后只寄那一个，任何队员置顶都算。
            strategy(bench, DispatchStrategy.PINNED);
            helper.assertTrue(bench.run() == MachineState.NO_PINNED && bench.insert(new ItemStack(Items.DIAMOND)) == 0, "Goods were accepted without a pinned task");
            data(bench).setQuestPinned(bench.owner, second.id, true);
            isolate(bench);
            helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND, 64)) == 57, "The pinned task did not ask for exactly what it needs");
            bench.run();
            helper.assertTrue(bench.progress(b) == 60 && bench.progress(a) == 12, "The pinned task was not mailed");
        } finally {
            DataManager.INSTANCE.invalidateTargets();
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void chosenTaskGetsTheProgress(GameTestHelper helper) throws Exception {
        Bench bench = upgraded(helper);
        // 同一个收件人、同一种东西的两个任务：手动寄件会先寄给快完成的，升级必须寄给它选中的。
        ParcelTask large = bench.task(Items.DIAMOND, 100), small = bench.task(Items.DIAMOND, 3);
        ParcelTask gold = bench.task(Items.GOLD_INGOT, 4), iron = bench.task(Items.IRON_INGOT, 6);
        bench.task(bench.quest, bench.npc + "other", Items.EMERALD, 1);
        isolate(bench);
        try {
            strategy(bench, DispatchStrategy.BOOK);
            bench.insert(new ItemStack(Items.DIAMOND, 3));
            pulse(bench);
            helper.assertTrue(bench.progress(large) == 3 && bench.progress(small) == 0, "The progress went to another task than the chosen one");
            // 凑齐的两个任务装进同一个包裹，另一个收件人的单独寄。
            bench.wraps(8, 8, 0);
            bench.insert(new ItemStack(Items.GOLD_INGOT, 4));
            bench.insert(new ItemStack(Items.IRON_INGOT, 6));
            bench.insert(new ItemStack(Items.EMERALD, 1));
            bench.run();
            helper.assertTrue(bench.progress(gold) == 4 && bench.progress(iron) == 6 && bench.wrapsLeft(8, 7, 0) && count(bench.machine.getInventory(), Items.EMERALD) == 1,
                    "Two finished tasks of one recipient did not share a parcel");
            bench.run();
            helper.assertTrue(bench.wrapsLeft(7, 7, 0) && count(bench.machine.getInventory(), Items.EMERALD) == 0, "The other recipient was forgotten");
            // 没有包装纸时合不起来，改为各用一个信封。
            ParcelTask tin = bench.task(Items.COPPER_INGOT, 1), coal = bench.task(Items.COAL, 1);
            isolate(bench);
            bench.wraps(2, 0, 0);
            bench.insert(new ItemStack(Items.COPPER_INGOT));
            bench.insert(new ItemStack(Items.COAL));
            bench.run();
            bench.run();
            helper.assertTrue(bench.progress(tin) == 1 && bench.progress(coal) == 1 && bench.wrapsLeft(0, 0, 0), "Envelopes were not used when a shared parcel was impossible");
            helper.assertTrue(bench.returned().isEmpty(), "Something was sent to the wrong recipient");
        } finally {
            DataManager.INSTANCE.invalidateTargets();
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void openChoicesAreLeftToPlayers(GameTestHelper helper) throws Exception {
        Bench bench = upgraded(helper);
        Quest left = quest(bench, "left"), right = quest(bench, "right"), start = quest(bench, "start"), up = quest(bench, "up"), down = quest(bench, "down");
        ParcelTask leftTask = bench.task(left, bench.npc, Items.DIAMOND, 10), rightTask = bench.task(right, bench.npc, Items.GOLD_INGOT, 10);
        // 互斥只写在一边，两边都不能自动挑。
        ((IQuestExtension) (Object) left).contactQuests$getRules().mutexIds.add(right.getCodeString());
        // FTB Quests 自带的分支：start 之后只能完成一个。
        CompoundTag settings = new CompoundTag();
        start.writeData(settings, bench.level.registryAccess());
        settings.putInt("max_completable_dependents", 1);
        start.readData(settings, bench.level.registryAccess());
        up.addDependency(start);
        down.addDependency(start);
        ParcelTask startTask = bench.task(start, bench.npc, Items.APPLE, 1), upTask = bench.task(up, bench.npc, Items.BREAD, 10);
        bench.task(down, bench.npc, Items.CAKE, 1);
        isolate(bench);
        try {
            helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND)) == 0 && bench.insert(new ItemStack(Items.GOLD_INGOT)) == 0 && bench.insert(new ItemStack(Items.BREAD)) == 0,
                    "Goods for an open choice or a task that cannot start were accepted");
            helper.assertTrue(noted(bench, "undecided"), "The skipped choice was not explained");
            bench.insert(new ItemStack(Items.APPLE));
            bench.run();
            helper.assertTrue(bench.progress(startTask) == 1 && bench.insert(new ItemStack(Items.BREAD)) == 0, "The built-in branch of FTB Quests was not recognised");

            // 队伍在一边已有进度后，只继续这一边。
            data(bench).setProgress(leftTask, 1);
            data(bench).setProgress(upTask, 1);
            helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND, 64)) == 9 && bench.insert(new ItemStack(Items.GOLD_INGOT)) == 0 && bench.insert(new ItemStack(Items.BREAD, 64)) == 9,
                    "The side the team had started was not continued");
            bench.run();
            bench.run();
            helper.assertTrue(data(bench).isCompleted(left) && data(bench).isCompleted(up) && bench.progress(rightTask) == 0, "The chosen sides were not finished");
            // 左边完成后，右边并不会因此锁上，也就没有什么可选的了；另一处分支则已经关闭。
            helper.assertTrue(bench.insert(new ItemStack(Items.GOLD_INGOT, 64)) == 10 && bench.insert(new ItemStack(Items.CAKE)) == 0, "A closed side was mailed");
            bench.run();
            helper.assertTrue(bench.progress(rightTask) == 10 && bench.run() == MachineState.NO_TASK, "The last open task was not finished");

            // 手动设收件人时，这些任务仍然可以寄。
            Bench manual = bench;
            manual.set(UPGRADE, ItemStack.EMPTY);
            Quest other = quest(bench, "other"), rival = quest(bench, "rival");
            ParcelTask otherTask = bench.task(other, bench.npc, Items.EMERALD, 2);
            bench.task(rival, bench.npc, Items.LAPIS_LAZULI, 2);
            ((IQuestExtension) (Object) rival).contactQuests$getRules().mutexIds.add(other.getCodeString());
            manual.machine.setRecipient(bench.npc);
            manual.insert(new ItemStack(Items.EMERALD, 2));
            manual.run();
            helper.assertTrue(bench.progress(otherTask) == 2, "A choice could not be mailed with a recipient set by hand");
        } finally {
            DataManager.INSTANCE.invalidateTargets();
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void unsuitableTasksAreSkipped(GameTestHelper helper) throws Exception {
        Bench bench = upgraded(helper);
        String speaker = bench.npc + "ai";
        ParcelTask talk = bench.task(bench.quest, speaker, Items.DIAMOND, 5);
        ParcelTask travelling = bench.task(Items.GOLD_INGOT, 10);
        var previous = NpcLlmConfig.INSTANCE.current();
        try {
            NpcLlmConfig.INSTANCE.configure(new NpcLlmConfig.Config(true, Map.of("mock", new NpcLlmConfig.Provider()),
                    Map.of(speaker, new NpcLlmConfig.Npc(true, "mock", "dispatcher fixture", "team"))));
            isolate(bench);
            helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND, 5)) == 0 && noted(bench, "personal"), "A task for an AI NPC was chosen");
            // 路上的数量要扣掉。
            NpcConfigManager.INSTANCE.getNpcData(bench.npc).setDeliveryTime(12000);
            bench.insert(new ItemStack(Items.GOLD_INGOT, 4));
            pulse(bench);
            var queue = TaskDeliverySavedData.Companion.get(bench.level);
            helper.assertTrue(queue.getPendingAmount(bench.team, travelling.id) == 4 && bench.insert(new ItemStack(Items.GOLD_INGOT, 64)) == 6, "Goods on their way were counted again");
            bench.run();
            helper.assertTrue(queue.getPendingAmount(bench.team, travelling.id) == 10 && bench.run() == MachineState.NO_TASK, "The rest was not sent");
            // 没有任务要的货物原样留着，也不耗材料。
            bench.set(3, new ItemStack(Items.DIRT, 9));
            bench.wraps(5, 5, 5);
            helper.assertTrue(bench.run() == MachineState.UNWANTED && ItemStack.matches(bench.get(3), new ItemStack(Items.DIRT, 9)) && bench.wrapsLeft(5, 5, 5)
                    && bench.progress(talk) == 0, "Goods nobody needs were touched");
        } finally {
            NpcLlmConfig.INSTANCE.configure(previous);
            DataManager.INSTANCE.invalidateTargets();
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void onlyWholeTasksAreMailedWhenAsked(GameTestHelper helper) throws Exception {
        Bench bench = upgraded(helper);
        ParcelTask small = bench.task(Items.DIAMOND, 10), large = bench.task(Items.IRON_INGOT, 1000);
        isolate(bench);
        try {
            bench.machine.setStrategy(DispatchStrategy.BOOK, true);
            bench.insert(new ItemStack(Items.DIAMOND, 9));
            pulse(bench);
            helper.assertTrue(bench.progress(small) == 0 && bench.run() == MachineState.WAITING, "An unfinished task was mailed");
            // 一个包裹装不下的任务，装满一个包裹就寄。
            for (int i = 0; i < 3; i++) bench.insert(new ItemStack(Items.IRON_INGOT, 64));
            bench.run();
            helper.assertTrue(bench.progress(large) == 0, "A parcel left before it was full");
            bench.insert(new ItemStack(Items.IRON_INGOT, 64));
            helper.assertTrue(bench.insert(new ItemStack(Items.IRON_INGOT, 64)) == 0, "One kind of goods took more than a parcel's worth of slots");
            bench.run();
            helper.assertTrue(bench.progress(large) == 256 && bench.progress(small) == 0, "A task larger than a parcel never left");
            bench.insert(new ItemStack(Items.DIAMOND, 1));
            bench.run();
            helper.assertTrue(bench.progress(small) == 10 && reload(bench).getOnlyComplete(), "A finished task was not mailed");
        } finally {
            DataManager.INSTANCE.invalidateTargets();
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void removingTheUpgradeKeepsTheGoods(GameTestHelper helper) throws Exception {
        Bench bench = upgraded(helper);
        List<Item> kinds = List.of(Items.DIAMOND, Items.EMERALD, Items.GOLD_INGOT, Items.IRON_INGOT, Items.COPPER_INGOT, Items.COAL, Items.APPLE);
        for (Item kind : kinds) bench.task(kind, 50);
        isolate(bench);
        try {
            for (Item kind : kinds) helper.assertTrue(bench.insert(new ItemStack(kind, 20)) == 20, "Seven kinds of goods did not fit");
            bench.set(UPGRADE, ItemStack.EMPTY);
            var restored = reload(bench);
            for (Item kind : kinds) helper.assertTrue(count(bench.machine.getInventory(), kind) == 20 && count(restored.getInventory(), kind) == 20, "Goods were lost with the upgrade: " + kind);
            // 没有升级后只能用前四格，后面的货仍然会寄出。
            bench.machine.setRecipient(bench.npc);
            helper.assertTrue(bench.insert(new ItemStack(Items.DIAMOND, 30)) == 30 && bench.insert(new ItemStack(Items.APPLE, 30)) == 0, "The extra slots stayed open without the upgrade");
            bench.run();
            for (Item kind : kinds) helper.assertTrue(count(bench.machine.getInventory(), kind) == 0, "Goods were stuck without the upgrade: " + kind);
            helper.assertTrue(bench.returned().isEmpty(), "Goods were wasted");

            // 手持升级右键装上，只有队员能装，也只能装一个。
            var held = new ItemStack(ModMachines.INSTANCE.getDISPATCH_UPGRADE().get(), 2);
            helper.assertTrue(!bench.machine.install(ContactQuestsBoundaryTests.player(bench.level), held) && bench.get(UPGRADE).isEmpty(), "A stranger changed the dispatcher");
            helper.assertTrue(bench.machine.install(bench.owner, held) && !bench.machine.install(bench.owner, held) && bench.get(UPGRADE).getCount() == 1, "The upgrade was not installed once");
        } finally {
            DataManager.INSTANCE.invalidateTargets();
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void unaddressedPackagesAreSorted(GameTestHelper helper) throws Exception {
        Bench bench = upgraded(helper);
        ParcelTask diamonds = bench.task(bench.quest, bench.npc + "a", Items.DIAMOND, 64), gold = bench.task(bench.quest, bench.npc + "b", Items.GOLD_INGOT, 10);
        bench.task(bench.quest, bench.npc + "c", Items.IRON_SWORD, 40);
        isolate(bench);
        try {
            // 有一样没有任务要时，整个包裹留着不拆。
            ItemStack mixed = pack(null, new ItemStack(Items.DIAMOND, 64), new ItemStack(Items.DIRT));
            bench.insert(mixed);
            helper.assertTrue(bench.run() == MachineState.UNWANTED && ItemStack.matches(bench.get(PARCEL), mixed), "A package with useless goods was opened");
            bench.set(PARCEL, pack("", new ItemStack(Items.DIAMOND, 64), new ItemStack(Items.GOLD_INGOT, 4)));
            bench.run();
            bench.run();
            helper.assertTrue(bench.progress(diamonds) == 64 && bench.progress(gold) == 0 && count(bench.machine.getInventory(), Items.GOLD_INGOT) == 4, "The package was not sorted by task");
            // 写了地址的按地址寄，不经过升级的缓冲。
            bench.insert(pack(bench.npc + "b", new ItemStack(Items.GOLD_INGOT, 5)));
            bench.run();
            helper.assertTrue(bench.progress(gold) == 5 && count(bench.machine.getInventory(), Items.GOLD_INGOT) == 4, "The address was ignored");
            // 放不下时整箱留着，一件都不少。
            for (int slot = 0; slot < 12; slot++) if (bench.get(slot).isEmpty()) bench.set(slot, new ItemStack(Items.DIRT));
            bench.set(5, ItemStack.EMPTY);
            ItemStack swords = pack(null, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD));
            bench.set(PARCEL, swords.copy());
            var status = bench.run();
            helper.assertTrue(status == MachineState.NO_ROOM && ItemStack.matches(bench.get(PARCEL), swords) && bench.get(5).isEmpty(), "A package was opened without enough room");
        } finally {
            DataManager.INSTANCE.invalidateTargets();
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 200)
    public static void crowdedDispatcherSendsWhatItHas(GameTestHelper helper) throws Exception {
        // 用别的测试不会用到的物品，因为要等它自己运转一段时间。
        List<Item> discs = List.of(Items.MUSIC_DISC_13, Items.MUSIC_DISC_CAT, Items.MUSIC_DISC_BLOCKS, Items.MUSIC_DISC_CHIRP, Items.MUSIC_DISC_FAR, Items.MUSIC_DISC_MALL,
                Items.MUSIC_DISC_MELLOHI, Items.MUSIC_DISC_STAL, Items.MUSIC_DISC_STRAD, Items.MUSIC_DISC_WARD, Items.MUSIC_DISC_11, Items.MUSIC_DISC_WAIT);
        Bench bench = upgraded(helper);
        List<ParcelTask> tasks = new ArrayList<>();
        for (Item disc : discs) tasks.add(bench.task(disc, 2));
        for (int i = 0; i < 12; i++) bench.set(i, new ItemStack(discs.get(i)));
        helper.assertTrue(bench.run() == MachineState.WAITING, "Unfinished goods left at once");
        helper.succeedWhen(() -> {
            helper.assertTrue(bench.progress(tasks.getFirst()) == 1, "The full dispatcher is still stuck");
            helper.assertTrue(IntStream.range(1, 12).allMatch(i -> bench.progress(tasks.get(i)) == 0 && !bench.get(i).isEmpty()), "More than one unfinished task was mailed");
        });
    }

    @GameTest(template = "contactquestsgametests.empty", batch = "mail_machines", timeoutTicks = 400)
    public static void aThousandTasksStayFast(GameTestHelper helper) throws Exception {
        Bench bench = upgraded(helper);
        for (int i = 0; i < 1000; i++) {
            ParcelTask task = new ParcelTask(ServerQuestFile.INSTANCE.newID(), bench.quest).setStackAndCount(new ItemStack(i % 2 == 0 ? Items.DIAMOND : Items.GOLD_INGOT), 50);
            task.setTargetAddressee(bench.npc + i % 50);
            bench.quest.addTask(task);
        }
        ContactQuestsTestUtil.refreshIndex(ServerQuestFile.INSTANCE);
        isolate(bench);
        try {
            bench.insert(new ItemStack(Items.DIAMOND, 7));
            long start = System.nanoTime();
            for (int i = 0; i < 1000; i++) {
                bench.handler().insertItem(1, new ItemStack(i % 3 == 0 ? Items.DIRT : Items.GOLD_INGOT), true);
                if (i % 20 == 0) bench.machine.run(bench.level);
            }
            long millis = (System.nanoTime() - start) / 1_000_000;
            LogUtils.getLogger().info("CQ_DISPATCH_1000: 1000 offers and 50 checks took {} ms", millis);
            helper.assertTrue(millis < 5000, "Choosing among 1000 tasks took " + millis + " ms");
        } finally {
            bench.quest.getChapter().removeQuest(bench.quest);
            ContactQuestsTestUtil.refreshIndex(ServerQuestFile.INSTANCE);
            DataManager.INSTANCE.invalidateTargets();
        }
        helper.succeed();
    }
}
