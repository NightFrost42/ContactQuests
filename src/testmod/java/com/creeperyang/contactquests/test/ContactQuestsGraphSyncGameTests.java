package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin;
import com.creeperyang.contactquests.compat.kubejs.QuestStateEventBridge;
import com.creeperyang.contactquests.quest.QuestGraphSync;
import com.creeperyang.contactquests.quest.reward.ParcelReward;
import com.creeperyang.contactquests.quest.task.PostcardTask;
import com.creeperyang.contactquests.quest.task.RedPacketTask;
import dev.ftb.mods.ftbquests.net.CreateObjectResponseMessage;
import dev.ftb.mods.ftbquests.net.DeleteObjectResponseMessage;
import dev.ftb.mods.ftbquests.net.EditObjectResponseMessage;
import dev.ftb.mods.ftbquests.net.SyncEditorPermissionMessage;
import dev.ftb.mods.ftbquests.net.SyncQuestsMessage;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.creeperyang.contactquests.test.ContactQuestsBoundaryTests.*;
import static com.creeperyang.contactquests.test.ContactQuestsReliabilityGameTests.online;

/** 任务图谱的写盘与同步合并、文案缓存、互斥判断和脚本接口的参数校验。 */
@GameTestHolder(ContactQuestsTestMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ContactQuestsGraphSyncGameTests {
    private ContactQuestsGraphSyncGameTests() {}

    /** 记录发给该玩家的模组数据包。 */
    static final class Recorder extends ServerGamePacketListenerImpl {
        private final List<String> packets = new ArrayList<>();

        Recorder(ServerPlayer player) {
            super(player.server, new Connection(PacketFlow.SERVERBOUND), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        // 假连接没有协商过通道，不声明的话 FTB 会直接跳过发送。
        @Override public boolean hasChannel(net.minecraft.resources.ResourceLocation id) { return true; }

        @Override public void send(Packet<?> packet) { send(packet, null); }

        @Override public void send(Packet<?> packet, PacketSendListener listener) {
            if (packet instanceof ClientboundCustomPayloadPacket custom) packets.add(custom.payload().type().id().toString());
        }

        private int count(net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?> type) {
            return Collections.frequency(packets, type.id().toString());
        }

        /** 收到整份任务的次数。 */
        int quests() { return count(SyncQuestsMessage.TYPE); }

        int created() { return count(CreateObjectResponseMessage.TYPE); }
        int edited() { return count(EditObjectResponseMessage.TYPE); }
        int deleted() { return count(DeleteObjectResponseMessage.TYPE); }
        /** 与任务内容有关的消息总数。 */
        int updates() { return quests() + created() + edited() + deleted(); }
    }

    @SuppressWarnings("unchecked")
    static List<ServerPlayer> players(ServerPlayer player) throws Exception {
        var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
        field.setAccessible(true);
        return (List<ServerPlayer>) field.get(player.server.getPlayerList());
    }

    static Path chapterFile(QuestObjectBase object) throws Exception {
        try (var chapters = Files.list(ServerQuestFile.INSTANCE.getFolder().resolve("chapters"))) {
            for (var candidate : chapters.toList()) if (Files.readString(candidate).contains(object.getCodeString())) return candidate;
        }
        throw new IllegalStateException("No saved chapter contains " + object.getCodeString());
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void scriptEditsAreSavedAndSyncedOncePerTick(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        var task = task(level, quest(level, "sync" + player.getUUID()), player.getUUID().toString(), 3);
        QuestGraphSync.INSTANCE.flush();
        Path path = chapterFile(task);
        String id = task.getCodeString();
        var recorder = new Recorder(player);
        var everyone = players(player);
        everyone.add(player);
        try {
            for (int count = 11; count <= 15; count++) helper.assertTrue(ContactKubeJSPlugin.editParcelTask(id, null, count, null), "Edit was rejected");
            var added = quest(level, "sync-added" + player.getUUID());
            helper.assertTrue(task.getCount() == 15 && ServerQuestFile.INSTANCE.get(added.id) == added, "Edits must be usable immediately");
            helper.assertTrue(recorder.updates() == 0 && !Files.readString(path).contains("count: 15L"),
                    "Each edit was still saved or sent on its own: " + recorder.packets);
            QuestGraphSync.INSTANCE.flush();
            helper.assertTrue(recorder.quests() == 0 && recorder.created() == 1 && recorder.edited() == 1 && Files.readString(path).contains("count: 15L"),
                    "One tick of edits must produce one save and one small update: " + recorder.packets);
            chapterFile(added);
            QuestGraphSync.INSTANCE.flush();
            helper.assertTrue(recorder.updates() == 2, "A tick without edits still sent quests");

            // 只属于当前存档的修改要同步给玩家，但不写共享的任务文件。
            var before = Files.getLastModifiedTime(path);
            helper.assertTrue(ContactKubeJSPlugin.editParcelTaskSaved(level, id, null, 21, null), "World edit was rejected");
            QuestGraphSync.INSTANCE.flush();
            helper.assertTrue(recorder.edited() == 2 && recorder.updates() == 3 && Files.getLastModifiedTime(path).equals(before),
                    "A per-world edit was not synced or rewrote the shared quest file");
        } finally {
            everyone.remove(player);
        }
        ContactKubeJSPlugin.editParcelTask(id, null, 17, null);
        helper.runAfterDelay(2, () -> {
            try {
                helper.assertTrue(Files.readString(path).contains("count: 17L"), "Edits were not written at the end of the tick");
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void largeOrUnclearChangesSendEveryQuest(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        String id = "cqtest:partial/" + player.getUUID();
        var graph = com.creeperyang.contactquests.quest.QuestGraphService.INSTANCE;
        graph.createChapter(level, id, "Partial");
        graph.createChapter(level, id + "/other", "Other");
        int most = com.creeperyang.contactquests.quest.QuestGraphChanges.MAX_UPDATES;
        for (int i = 0; i < most + 8; i++) graph.createQuest(level, id, id + "/" + i, "Quest " + i, java.util.Map.of("description", List.of("Text")));
        QuestGraphSync.INSTANCE.flush();
        var recorder = new Recorder(player);
        var everyone = players(player);
        everyone.add(player);
        try {
            record Case(String name, boolean everything, Runnable change) {}
            var cases = List.of(
                    new Case(most + " edits", false, () -> { for (int i = 0; i < most; i++) graph.updateQuest(level, id + "/" + i, java.util.Map.of("x", 200 + i)); }),
                    new Case(most + 1 + " edits", true, () -> { for (int i = 0; i <= most; i++) graph.updateQuest(level, id + "/" + i, java.util.Map.of("x", 400 + i)); }),
                    new Case("a new task", false, () -> graph.addTask(level, id + "/0", id + "/task", "checkmark", new CompoundTag())),
                    new Case("removing a quest others need", false, () -> {
                        graph.updateQuest(level, id + "/3", java.util.Map.of("dependencies", List.of(id + "/4"), "mutex", List.of(id + "/4")));
                        QuestGraphSync.INSTANCE.flush();
                        graph.deleteQuest(level, id + "/4");
                    }),
                    new Case("moving to another chapter", true, () -> graph.moveQuest(level, id + "/5", id + "/other")),
                    new Case("removing a text", true, () -> com.creeperyang.contactquests.quest.QuestGraphBatch.Companion.run(level, false, batch -> {
                        batch.quest(id, id + "/6", java.util.Map.of("title", "Quest 6"));
                        return kotlin.Unit.INSTANCE;
                    })),
                    new Case("an unrecorded change", true, () -> QuestGraphSync.INSTANCE.graphChanged(ServerQuestFile.INSTANCE)),
                    // 别的模组或旧脚本直接改 FTB 的任务文件，没有经过这里的接口。
                    new Case("a quest added behind our back", true, () -> {
                        var chapter = graph.getChapter(level, id);
                        chapter.addQuest(new dev.ftb.mods.ftbquests.quest.Quest(ServerQuestFile.INSTANCE.newID(), chapter));
                        ContactQuestsTestUtil.refreshIndex(ServerQuestFile.INSTANCE);
                        graph.updateQuest(level, id + "/7", java.util.Map.of("x", 5));
                    }),
                    new Case("a quest removed behind our back", true, () -> {
                        var quests = graph.getChapter(level, id).getQuests();
                        quests.get(quests.size() - 1).getChapter().removeQuest(quests.get(quests.size() - 1));
                        ContactQuestsTestUtil.refreshIndex(ServerQuestFile.INSTANCE);
                        graph.updateQuest(level, id + "/7", java.util.Map.of("x", 6));
                    }),
                    new Case("a player who just joined", true, () -> {
                        QuestGraphSync.joined(player);
                        graph.updateQuest(level, id + "/7", java.util.Map.of("x", 7));
                    }),
                    new Case("the tick after joining", false, () -> graph.updateQuest(level, id + "/7", java.util.Map.of("x", 8))));
            for (var test : cases) {
                test.change.run();
                recorder.packets.clear();
                QuestGraphSync.INSTANCE.flush();
                helper.assertTrue(recorder.quests() == (test.everything ? 1 : 0) && (test.everything || recorder.updates() > 0),
                        test.name + " was sent the wrong way: " + recorder.packets);
                // 客户端收到全量同步后会忘记编辑权限，不补发的话正在编辑的管理员要重新登录才能继续。
                helper.assertTrue(recorder.count(SyncEditorPermissionMessage.TYPE) == recorder.quests(), test.name + ": editor permission was not restored");
            }
            graph.deleteQuest(level, id + "/8");
            graph.createQuest(level, id, id + "/8", "Again");
            graph.createQuest(level, id, id + "/brief", "Brief");
            graph.deleteQuest(level, id + "/brief");
            recorder.packets.clear();
            QuestGraphSync.INSTANCE.flush();
            helper.assertTrue(recorder.quests() == 0 && recorder.deleted() == 1 && recorder.created() == 1 && recorder.packets.indexOf(DeleteObjectResponseMessage.TYPE.id().toString())
                    < recorder.packets.indexOf(CreateObjectResponseMessage.TYPE.id().toString()), "A replaced quest was not removed before it was added: " + recorder.packets);
            com.creeperyang.contactquests.quest.QuestGraphBatch.Companion.run(level, true, batch -> {
                batch.quest(id + "/other", id + "/9");
                return kotlin.Unit.INSTANCE;
            });
            graph.updateQuest(level, id + "/9", java.util.Map.of("x", 9));
            recorder.packets.clear();
            QuestGraphSync.INSTANCE.flush();
            helper.assertTrue(recorder.updates() == 1 && recorder.edited() == 1, "Undone work changed what was sent: " + recorder.packets);
        } finally {
            everyone.remove(player);
        }
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void teamTextsSyncOnceAndSurviveScriptErrors(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var player = player(level);
        var quest = quest(level, "texts" + player.getUUID());
        String suffix = player.getUUID().toString().substring(0, 8);
        String empty = "<cq_null_" + suffix + ">", broken = "<cq_error_" + suffix + ">", normal = "<cq_text_" + suffix + ">";
        var postcards = List.of(new PostcardTask(ServerQuestFile.INSTANCE.newID(), quest), new PostcardTask(ServerQuestFile.INSTANCE.newID(), quest),
                new PostcardTask(ServerQuestFile.INSTANCE.newID(), quest));
        postcards.get(0).setPostcardText("A" + empty + "B");
        postcards.get(1).setPostcardText("C" + broken);
        postcards.get(2).setPostcardText("D" + normal);
        var packet = new RedPacketTask(ServerQuestFile.INSTANCE.newID(), quest);
        packet.setItemStack(new ItemStack(Items.GOLD_INGOT));
        packet.setBlessing("E" + normal);
        for (var task : postcards) { task.setTargetAddressee("CQTexts_" + suffix); quest.addTask(task); }
        packet.setTargetAddressee("CQTexts_" + suffix);
        quest.addTask(packet);
        ContactQuestsTestUtil.refreshIndex(ServerQuestFile.INSTANCE);
        com.creeperyang.contactquests.data.DataManager.INSTANCE.ensureTargetsFresh();

        var event = new ContactKubeJSPlugin.RegisterReplacersEvent();
        var recorder = new Recorder(player);
        try {
            event.registerPostcardTask(empty, (p, t) -> null);
            event.registerPostcardTask(broken, (p, t) -> { throw new IllegalStateException("expected test failure"); });
            event.registerPostcardTask(normal, (p, t) -> "100%");
            event.registerRedPacketTask(normal, (p, t) -> "100%");
            online(level).put(player.getUUID(), player);
            ContactKubeJSPlugin.INSTANCE.updatePlayerTaskCache(player);
            var team = (ITeamDataExtension) (Object) ServerQuestFile.INSTANCE.getOrCreateTeamData(player);
            helper.assertTrue("AB".equals(team.contactQuests$getPostcardText(postcards.get(0).id))
                            && "D100%".equals(team.contactQuests$getPostcardText(postcards.get(2).id))
                            && "E100%".equals(team.contactQuests$getRedPacketBlessing(packet.id)),
                    "One failing placeholder stopped the other texts from updating");
            helper.assertTrue(recorder.packets.size() == 1, "Texts were synced one task at a time: " + recorder.packets);
            ContactKubeJSPlugin.INSTANCE.updatePlayerTaskCache(player);
            helper.assertTrue(recorder.packets.size() == 1, "Unchanged texts were sent again");
        } finally {
            online(level).remove(player.getUUID());
            for (String key : List.of(empty, broken, normal)) PostcardTask.PostcardPlaceholderSupport.INSTANCE.getReplacers().remove(key);
            RedPacketTask.RedPacketPlaceholderSupport.INSTANCE.getReplacers().remove(normal);
        }
        helper.succeed();
    }

    private static void mutex(GameTestHelper helper, Quest quest, String mode, String... ids) {
        var tag = new CompoundTag();
        var registries = helper.getLevel().registryAccess();
        quest.writeData(tag, registries);
        var list = new ListTag();
        for (String id : ids) list.add(StringTag.valueOf(id));
        tag.put("cq_mutex_ids", list);
        tag.putString("cq_mutex_mode", mode);
        quest.readData(tag, registries);
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void mutexIgnoresDeletedQuests(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(level);
        var first = quest(level, "mutex-a" + player.getUUID());
        var second = quest(level, "mutex-b" + player.getUUID());
        var locked = quest(level, "mutex-c" + player.getUUID());
        String missing = "7ABCDEF012345678";
        var data = ServerQuestFile.INSTANCE.getOrCreateTeamData(player);
        var extension = (IQuestExtension) (Object) locked;

        mutex(helper, locked, "ALL", missing);
        helper.assertTrue(!extension.contactQuests$isLockedByMutex(data), "Only deleted quests were left, yet the quest was locked");
        mutex(helper, locked, "ALL", first.getCodeString(), missing, second.getCodeString());
        data.setCompleted(first.id, new java.util.Date());
        helper.assertTrue(!extension.contactQuests$isLockedByMutex(data), "Locked before every existing quest was finished");
        data.setCompleted(second.id, new java.util.Date());
        helper.assertTrue(extension.contactQuests$isLockedByMutex(data), "A deleted quest kept the rule from ever applying");
        helper.succeed();
    }

    @GameTest(template = "contactquestsgametests.empty", timeoutTicks = 200)
    public static void scriptsCannotCreateUnusableMail(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(level);
        var quest = quest(level, "invalid" + player.getUUID());
        var task = task(level, quest, player.getUUID().toString(), 4);
        var reward = new ParcelReward(ServerQuestFile.INSTANCE.newID(), quest);
        reward.setItem(new ItemStack(Items.APPLE));
        reward.setCount(2);
        quest.addReward(reward);
        ContactQuestsTestUtil.refreshIndex(ServerQuestFile.INSTANCE);

        String target = task.getTargetAddressee();
        helper.assertTrue(!ContactKubeJSPlugin.editParcelTask(task.getCodeString(), new ItemStack(Items.DIRT), 0, target + "_x")
                && !ContactKubeJSPlugin.editParcelTaskSaved(level, task.getCodeString(), null, -5, null)
                && task.getCount() == 4 && task.getItemStack().is(Items.DIAMOND) && task.getTargetAddressee().equals(target),
                "An impossible task amount was accepted or partly applied");
        helper.assertTrue(!ContactKubeJSPlugin.editParcelReward(reward.getCodeString(), null, 0, null, null)
                && !ContactKubeJSPlugin.editParcelReward(reward.getCodeString(), null, 5, -1, null) && reward.getCount() == 2
                && ContactKubeJSPlugin.editParcelReward(reward.getCodeString(), null, 5, 0, null) && reward.getCount() == 5,
                "Reward amounts were not validated");

        ItemStack normal = ContactKubeJSPlugin.createPostcard("", "text", List.of(), "", false);
        for (String style : new String[]{"Not A Style", "a:b:c", null}) {
            helper.assertTrue(ItemStack.isSameItemSameComponents(normal, ContactKubeJSPlugin.createPostcard("", "text", List.of(), style, false)),
                    "An invalid style did not fall back to the default card: " + style);
        }
        // 测试脚本注册了全部三种状态事件，这里确认监听者检测没有失灵。
        helper.assertTrue(QuestStateEventBridge.INSTANCE.hasListeners(), "Registered script listeners were not detected");
        helper.succeed();
    }
}
