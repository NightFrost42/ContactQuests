package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.data.TaskDeliverySavedData;
import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.QuestKeys;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.Task;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;

/** 通讯录联网测试的服务端部分：真实的任务、进度和在途邮件，客户端只能从同步过来的数据里看到。 */
final class ContactQuestsContactBookFixtures {
    static final String ROOT = "cqtest:contact_book_client", SUFFIX = "·通讯", TAG = "CQContactBookClient";
    /** 路上要走这么久，留够时间让客户端先看到“在路上”。 */
    private static final int TRAVEL = 300;

    private ContactQuestsContactBookFixtures() {}

    static long id(String name) { return QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, ROOT + "/" + name); }

    private static Task task(String name) { return ServerQuestFile.INSTANCE.getTask(id(name)); }

    private static void change(ServerPlayer player, Consumer<QuestGraphBatch> change) {
        var result = QuestGraphBatch.Companion.run(player.serverLevel(), false, batch -> {
            change.accept(batch);
            return kotlin.Unit.INSTANCE;
        });
        if (!result.getOk()) throw new IllegalStateException(result.toString());
    }

    static void run(ServerPlayer player, String phase) {
        var data = ServerQuestFile.INSTANCE.getOrCreateTeamData(player);
        switch (phase) {
            case "prepare" -> {
                change(player, batch -> {
                    ContactQuestsContactBookGameTests.define(batch, ROOT, SUFFIX, TAG);
                    // 凑满两页。
                    for (int i = 1; i <= 4; i++) batch.quest(ROOT, ROOT + "/neighbour" + i, Map.of("tasks", List.of(
                            Map.of("key", ROOT + "/neighbour_task" + i, "type", "parcel", "npc", "邻居" + i + SUFFIX, "item", "minecraft:apple", "count", i))));
                });
                data.setProgress(task("iron"), 10);
                TaskDeliverySavedData.Companion.get(player.server.overworld()).addParcel(player, id("iron"), TRAVEL, "会长" + SUFFIX, 14,
                        data.getTeamId(), "item.minecraft.iron_ingot");
            }
            case "finish" -> {
                data.setProgress(task("iron"), 64);
                data.setProgress(task("gold"), 8);
            }
            case "clean" -> change(player, batch -> ContactQuestsContactBookGameTests.remove(batch, ROOT));
            default -> throw new IllegalArgumentException(phase);
        }
    }
}
