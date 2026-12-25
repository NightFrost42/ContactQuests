package com.creeperyang.contactquests.test;

import static com.creeperyang.contactquests.test.ContactQuestsContactBookFixtures.SUFFIX;
import static com.creeperyang.contactquests.test.ContactQuestsMailUiAssertions.contacts;
import static com.creeperyang.contactquests.test.ContactQuestsMailUiAssertions.gui;
import static com.creeperyang.contactquests.test.ContactQuestsMailUiAssertions.read;
import static com.creeperyang.contactquests.test.ContactQuestsMailUiAssertions.require;
import static com.creeperyang.contactquests.test.ContactQuestsMailUiAssertions.scroll;
import static com.creeperyang.contactquests.test.ContactQuestsMailUiAssertions.search;

import com.creeperyang.contactquests.client.ClientMailStatus;
import com.creeperyang.contactquests.client.gui.ContactBookView;
import com.creeperyang.contactquests.client.gui.MailLogScreen;
import com.creeperyang.contactquests.data.ContactBook;
import com.creeperyang.contactquests.quest.task.ContactTask;
import dev.ftb.mods.ftblibrary.ui.input.MouseButton;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;

/**
 * 通讯录的联网测试：任务、进度和邮件都在服务器上，客户端只用网络同步来的数据。
 * 单机和独立服务器各跑一次，结果必须一样。
 */
final class ContactQuestsContactBookClientAssertions {
    /** 返回 false 表示数据还没到，下一个 tick 再看。 */
    private interface Check { boolean run() throws Exception; }
    /** done 不为空时，这一步通过就代表整个用例通过。 */
    private record Step(String id, Check check, String done) {}

    private static final List<Step> STEPS = List.of(
            new Step("synced", ContactQuestsContactBookClientAssertions::open, null),
            new Step("synced", ContactQuestsContactBookClientAssertions::listed,
                    "People, remaining amounts and mail on the way arrive from the server; locked, hidden, later and reward-only names appear nowhere"),
            new Step("pages", ContactQuestsContactBookClientAssertions::turnPages, null),
            new Step("pages", ContactQuestsContactBookClientAssertions::openQuest,
                    "The next button and the wheel turn pages of synced contacts, and a click on the second page opens that person's quest"),
            new Step("progress", ContactQuestsContactBookClientAssertions::delivered, null),
            new Step("progress", ContactQuestsContactBookClientAssertions::unlocked,
                    "The open page follows a delivery and a finished quest: new people appear only after they are unlocked"),
            new Step("progress", ContactQuestsContactBookClientAssertions::removed, null));

    private static int index, waited;

    private ContactQuestsContactBookClientAssertions() {}

    /** 返回 true 表示已经做完。 */
    static boolean run() {
        var step = STEPS.get(index);
        try {
            if (index == 0 && waited == 0) command("prepare");
            if (!step.check.run()) {
                if (++waited > 900) throw new IllegalStateException("The expected data did not arrive");
                return false;
            }
            if (step.done != null) ContactQuestsClientTestController.assertCase("client.contacts." + step.id, true, step.done);
        } catch (Throwable error) {
            var cause = error instanceof java.lang.reflect.InvocationTargetException ? error.getCause() : error;
            ContactQuestsClientTestController.assertCase("client.contacts." + step.id, false, "Step " + index + ": " + cause + " " + java.util.Arrays.stream(
                    cause.getStackTrace()).limit(6).map(StackTraceElement::toString).toList());
            if (index < STEPS.size() - 1) command("clean");
            index = STEPS.size() - 1;
        }
        waited = 0;
        if (++index < STEPS.size()) return false;
        index = 0;
        Minecraft.getInstance().setScreen(null);
        return true;
    }

    private static void command(String phase) { ContactQuestsClientTestController.sendServerCommand("contactquests_test contacts " + phase); }

    private static ContactTask task(String name) {
        return (ContactTask) ClientQuestFile.INSTANCE.getTask(ContactQuestsContactBookFixtures.id(name));
    }

    private static void openLog() {
        var screen = new MailLogScreen();
        screen.openGui();
        screen.getContactsButton().onClicked(MouseButton.LEFT);
    }

    private static ContactBook.Contact contact(String name) throws Exception {
        return contacts().stream().filter(it -> it.getName().equals(name + SUFFIX)).findFirst().orElse(null);
    }

    /** 界面上能看到的一切：名字、每一行和每个格子的说明，再加上服务器为通讯录发来的名字。 */
    private static String shown() throws Exception {
        var book = (ContactBookView) read(gui(MailLogScreen.class), "book");
        var text = new StringBuilder();
        for (var contact : book.contacts()) {
            for (int x = 50; x < ContactBookView.WIDTH; x += 10) {
                var list = new TooltipList();
                book.tooltip(contact, x, list);
                list.getLines().forEach(line -> text.append(line.getString()).append('\n'));
            }
        }
        ClientMailStatus.INSTANCE.getMet().forEach(row -> text.append(row.getPeer()).append('\n'));
        return text.toString();
    }

    private static void unseen(String... names) throws Exception {
        String text = shown();
        for (String name : names) require(!text.contains(name + SUFFIX), name + " was given away: " + text);
    }

    private static boolean open() {
        var iron = task("iron");
        var data = ClientQuestFile.INSTANCE.selfTeamData;
        if (iron == null || data.getProgress(iron) != 10 || ClientMailStatus.INSTANCE.pending(iron, data) != 14) return false;
        openLog();
        return true;
    }

    private static boolean listed() throws Exception {
        var met = ClientMailStatus.INSTANCE.getMet();
        if (met == null || met.stream().noneMatch(row -> row.getPeer().equals("会长" + SUFFIX)) || contact("会长") == null
                || contact("会长").getOnTheWay() != 1) return false;
        var names = contacts().stream().map(ContactBook.Contact::getName).filter(name -> name.endsWith(SUFFIX))
                .map(name -> name.replace(SUFFIX, "")).collect(Collectors.toSet());
        require(names.equals(Set.of("会长", "同学", "先来", "邻居1", "邻居2", "邻居3", "邻居4")), "Wrong people: " + names);
        var wants = contact("会长").getWants();
        require(contact("会长").getMissing() == 2 && wants.get(0).getTask() == task("iron") && wants.get(0).getRemaining() == 40
                && wants.get(1).getRemaining() == 8, "Wrong amounts after subtracting the mail on the way");
        unseen("后到", "未解锁", "秘密", "幽灵", "寄奖励", "旅商");
        search("秘密");
        require(contacts().isEmpty(), "Searching finds a hidden person");
        search("");
        ContactQuestsClientTestController.screenshot("contacts-network");
        return true;
    }

    private static boolean turnPages() throws Exception {
        search(SUFFIX);
        var screen = gui(MailLogScreen.class);
        require(contacts().size() == 7 && read(screen, "page").equals(0), "Searching should list seven people on two pages");
        screen.getNextButton().onClicked(MouseButton.LEFT);
        require(read(screen, "page").equals(1), "The next button did not turn the page");
        scroll(-1);
        require(read(screen, "page").equals(1), "Turned past the last page");
        scroll(1);
        require(read(screen, "page").equals(0), "The wheel did not turn back");
        scroll(-1);
        require(read(screen, "page").equals(1), "The wheel did not turn the page");
        return true;
    }

    private static boolean openQuest() throws Exception {
        var screen = gui(MailLogScreen.class);
        var quest = contacts().get(5).getWants().get(0).getTask().getQuest();
        int x = screen.getX() + 60, y = screen.getY() + 58;
        screen.updateGui(x, y, 0);
        Minecraft.getInstance().screen.mouseClicked(x, y, 0);
        require(gui(QuestScreen.class).getViewedQuest() == quest, "Clicking opened another quest");
        Minecraft.getInstance().setScreen(null);
        openLog();
        return true;
    }

    /** 界面开着的时候邮件送达。 */
    private static boolean delivered() throws Exception {
        var chief = contact("会长");
        if (chief == null || chief.getOnTheWay() != 0 || ClientQuestFile.INSTANCE.selfTeamData.getProgress(task("iron")) != 24) return false;
        if (chief.getMail() == null || chief.getMail().getTime() == 0 || chief.getWants().get(0).getRemaining() != 40) return false;
        unseen("后到", "未解锁", "秘密", "幽灵", "寄奖励", "旅商");
        command("finish");
        return true;
    }

    private static boolean unlocked() throws Exception {
        if (contact("未解锁") == null || contact("旅商") == null) return false;
        require(contact("会长").getWants().isEmpty() && contact("旅商").getChoices().size() == 1, "Finished tasks are still asked for");
        unseen("后到", "秘密", "幽灵", "寄奖励");
        command("clean");
        return true;
    }

    private static boolean removed() { return ClientQuestFile.INSTANCE.getTask(ContactQuestsContactBookFixtures.id("iron")) == null; }
}
