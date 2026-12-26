package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.order.OrderMarks;
import com.creeperyang.contactquests.quest.QuestKeys;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import net.minecraft.client.Minecraft;

/** 真实客户端里看到的轮换订单，数据由 {@link ContactQuestsOrderFixtures} 在服务器上准备。 */
final class ContactQuestsOrderClientAssertions {
    private ContactQuestsOrderClientAssertions() {}

    static void run(String phase) {
        String id = "client.orders." + phase;
        try {
            check(phase.equals("open"));
            ContactQuestsClientTestController.assertCase(id, true, "The client shows the open orders with progress and deadline"
                    + (phase.equals("open") ? ", and the closed one its team still waits for" : ""));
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
        if (open.size() != 2 || shown.size() != (waiting ? 3 : 2)) throw new IllegalStateException("The quest book shows " + shown.stream().map(quest -> quest.getTitle().getString()).toList());
        for (var quest : shown) {
            var note = OrderMarks.note(quest, Minecraft.getInstance().level.getDayTime(), System.currentTimeMillis());
            if (note == null || !quest.getSubtitle().getString().contains(note.getString())) {
                throw new IllegalStateException(quest.getTitle().getString() + " shows \"" + quest.getSubtitle().getString() + "\" instead of " + (note == null ? "a deadline" : note.getString()));
            }
        }
        long progress = open.stream().flatMap(quest -> quest.getTasks().stream()).mapToLong(file.selfTeamData::getProgress).sum();
        if (progress != 3) throw new IllegalStateException("The client knows of " + progress + " delivered items instead of 3");
    }
}
