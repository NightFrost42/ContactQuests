package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.order.OrderMarks;
import com.creeperyang.contactquests.quest.QuestKeys;
import dev.architectury.networking.NetworkManager;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.net.ClaimRewardMessage;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.client.Minecraft;

/** 真实客户端里看到的轮换订单，数据由 {@link ContactQuestsOrderFixtures} 在服务器上准备。 */
final class ContactQuestsOrderClientAssertions {
    private ContactQuestsOrderClientAssertions() {}

    static void run(String phase) {
        String id = "client.orders." + phase;
        try {
            check(phase.equals("open"));
            ContactQuestsClientTestController.assertCase(id, true, "The client shows the open orders with progress and deadline"
                    + (phase.equals("open") ? ", the closed one its team still waits for, and a finished one that came back with its reward" : ""));
        } catch (Exception | LinkageError error) {
            ContactQuestsClientTestController.assertCase(id, false, error.toString());
        }
    }

    private static void check(boolean waiting) {
        var file = ClientQuestFile.INSTANCE;
        var chapter = file.getChapter(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.CHAPTER, ContactQuestsOrderFixtures.CHAPTER));
        if (chapter == null) throw new IllegalStateException("The chapter did not arrive");
        var shown = chapter.getQuests().stream().filter(quest -> quest.isVisible(file.selfTeamData)).toList();
        var open = shown.stream().filter(quest -> !OrderMarks.closed(quest)).toList();
        if (open.size() != 2 || shown.size() != (waiting ? 4 : 2)) throw new IllegalStateException("The quest book shows " + shown.stream().map(quest -> quest.getTitle().getString()).toList());
        for (var quest : shown) {
            // 做完的只等领奖励，不再写截止时间。
            if (file.selfTeamData.isCompleted(quest)) {
                if (!quest.getSubtitle().getString().isEmpty()) throw new IllegalStateException(quest.getTitle().getString() + " is done but shows \"" + quest.getSubtitle().getString() + "\"");
                continue;
            }
            var note = OrderMarks.note(quest, Minecraft.getInstance().level.getDayTime(), System.currentTimeMillis());
            if (note == null || !quest.getSubtitle().getString().contains(note.getString())) {
                throw new IllegalStateException(quest.getTitle().getString() + " shows \"" + quest.getSubtitle().getString() + "\" instead of " + (note == null ? "a deadline" : note.getString()));
            }
        }
        long progress = open.stream().flatMap(quest -> quest.getTasks().stream()).mapToLong(file.selfTeamData::getProgress).sum();
        if (progress != 3) throw new IllegalStateException("The client knows of " + progress + " delivered items instead of 3");
        if (waiting) claim(file.selfTeamData, file.getQuest(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.QUEST, ContactQuestsOrderFixtures.key(1, 2))));
    }

    /** 放回来的订单看起来就是做完了、等着领奖励，点一下就能领。 */
    private static void claim(TeamData team, Quest quest) {
        if (quest == null || !quest.isVisible(team) || !team.isCompleted(quest)) throw new IllegalStateException("The finished order did not come back: " + quest);
        var task = quest.getTasks().iterator().next();
        String progress = task.formatProgress(team, team.getProgress(task));
        if (!team.isCompleted(task) || !progress.equals("4")) throw new IllegalStateException("The task of the finished order shows " + progress);
        var player = Minecraft.getInstance().player.getUUID();
        var reward = quest.getRewards().iterator().next();
        if (!team.isRewardReadyToClaim(player, reward) || !team.hasUnclaimedRewards(player, quest)) throw new IllegalStateException("The reward of the finished order cannot be claimed");
        NetworkManager.sendToServer(new ClaimRewardMessage(reward.id, true));
    }
}
