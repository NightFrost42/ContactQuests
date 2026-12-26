package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.client.ClientMailStatus;
import com.creeperyang.contactquests.client.gui.MailLogScreen;
import com.creeperyang.contactquests.client.gui.PostcardTextScreen;
import com.creeperyang.contactquests.client.gui.RecipientSelectionScreen;
import com.creeperyang.contactquests.client.gui.ValidParcelItemsScreen;
import com.creeperyang.contactquests.config.PostcardTextConfig;
import com.creeperyang.contactquests.config.RecipientConfig;
import com.creeperyang.contactquests.data.ContactBook;
import com.creeperyang.contactquests.data.MailKind;
import com.creeperyang.contactquests.data.MailRecord;
import com.creeperyang.contactquests.data.MailState;
import com.creeperyang.contactquests.network.MailPageMessage;
import com.creeperyang.contactquests.order.OrderMarks;
import com.creeperyang.contactquests.quest.reward.ParcelChoiceReward;
import com.creeperyang.contactquests.quest.reward.ParcelRandomReward;
import com.creeperyang.contactquests.quest.reward.ParcelReward;
import com.creeperyang.contactquests.quest.reward.PostcardReward;
import com.creeperyang.contactquests.quest.reward.RedPacketReward;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.creeperyang.contactquests.quest.task.PostcardTask;
import com.creeperyang.contactquests.quest.task.RedPacketTask;
import com.creeperyang.contactquests.quest.reward.RewardRegistry;
import com.creeperyang.contactquests.quest.task.TaskRegistry;
import com.creeperyang.contactquests.utils.QuestObjectText;
import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.config.ConfigValue;
import dev.ftb.mods.ftblibrary.config.ui.EditConfigScreen;
import dev.ftb.mods.ftblibrary.config.ui.SelectItemStackScreen;
import dev.ftb.mods.ftblibrary.ui.BaseScreen;
import dev.ftb.mods.ftblibrary.ui.Button;
import dev.ftb.mods.ftblibrary.ui.IScreenWrapper;
import dev.ftb.mods.ftblibrary.ui.Panel;
import dev.ftb.mods.ftblibrary.ui.TextBox;
import dev.ftb.mods.ftblibrary.ui.Widget;
import dev.ftb.mods.ftblibrary.ui.input.MouseButton;
import dev.ftb.mods.ftblibrary.util.TooltipList;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** 编辑器里的收件人与正文、默认标题、寄件单上的说明和邮件记录翻页，都在真实界面里操作一遍。 */
final class ContactQuestsMailUiAssertions {
    private static final String NPC = "CQ收件人", OTHER = "CQ另一位", TYPED = "CQ新名字";

    private interface Check { void run() throws Exception; }
    /** 一步操作。done 不为空时，这一步通过就代表整个用例通过。 */
    private record Step(String id, Check check, String done) {}

    private static final List<Step> STEPS = List.of(
            new Step("editor_fields", ContactQuestsMailUiAssertions::editorFields,
                    "Every mail field in all task and reward editors has a name, a hover explanation and readable value; the name to send to comes first"),
            new Step("default_titles", ContactQuestsMailUiAssertions::defaultTitles,
                    "Untitled mail tasks describe who gets what instead of showing the task type"),
            new Step("slip_notes", ContactQuestsMailUiAssertions::slipNotes,
                    "The slip states why it cannot be sent, then how many matching items are carried, without hovering"),
            new Step("order_deadline", ContactQuestsMailUiAssertions::orderDeadline,
                    "The quest book, the task icon and the slip show how long a rotating order stays open and that a closed one takes no mail"),
            new Step("recipient_picker", ContactQuestsMailUiAssertions::openPicker, null),
            new Step("recipient_picker", ContactQuestsMailUiAssertions::pickKnownName, null),
            new Step("recipient_picker", ContactQuestsMailUiAssertions::typeNewName, null),
            new Step("recipient_picker", ContactQuestsMailUiAssertions::useTypedName, null),
            new Step("recipient_picker", () -> type(TYPED + "甲"), null),
            new Step("recipient_picker", ContactQuestsMailUiAssertions::confirmTypedName, null),
            new Step("recipient_picker", () -> type(TYPED), null),
            new Step("recipient_picker", ContactQuestsMailUiAssertions::enterTypedName, null),
            new Step("recipient_picker", ContactQuestsMailUiAssertions::escapePicker, null),
            new Step("recipient_picker", ContactQuestsMailUiAssertions::cancelPicker,
                    "The picker lists used names, takes typing without a click, accepts a typed name by its row, by Confirm and by Enter, keeps the value on Esc and Cancel and returns to the same editor"),
            new Step("new_object_settings", () -> create(0), null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::pickItem, null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::confirmNew, null),
            new Step("new_object_settings", () -> create(1), null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::pickItem, null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::confirmNew, null),
            new Step("new_object_settings", () -> create(2), null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::pickItem, null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::confirmNew, null),
            new Step("new_object_settings", () -> create(3), null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::pickItem, null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::confirmNew, null),
            new Step("new_object_settings", () -> create(0), null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::pickItem, null),
            new Step("new_object_settings", ContactQuestsMailUiAssertions::cancelNew,
                    "A new parcel or red packet, as a task or as a reward, asks for its settings right after the item, and Cancel creates nothing"),
            new Step("postcard_text", ContactQuestsMailUiAssertions::openText, null),
            new Step("postcard_text", ContactQuestsMailUiAssertions::writeText, null),
            new Step("postcard_text", ContactQuestsMailUiAssertions::discardText, null),
            new Step("postcard_text", ContactQuestsMailUiAssertions::confirmDiscard,
                    "Multi-line text round-trips as \\n, placeholders are inserted, wrapping uses the whole box and leaving asks before discarding"),
            new Step("mail_log_wheel", ContactQuestsMailUiAssertions::wheel,
                    "The wheel turns pages in both directions and stops at the first and last page"),
            new Step("contacts", ContactQuestsMailUiAssertions::openContacts, null),
            new Step("contacts", ContactQuestsMailUiAssertions::searchContacts, null),
            new Step("contacts", ContactQuestsMailUiAssertions::openContactQuest, null),
            new Step("contacts", ContactQuestsMailUiAssertions::contactsAreRemembered,
                    "Contacts list who waits for what, can be searched by name or item, open the quest of a clicked row and stay the open page"));

    private static int index, waited;
    private static Chapter chapter;
    private static ParcelTask parcel;
    private static RedPacketTask packet;
    private static PostcardTask card;
    private static EditConfigScreen editor;
    private static ConfigValue<?> value;
    private static final List<ItemStack> inventory = new ArrayList<>();
    private static final List<Object> created = new ArrayList<>();

    private ContactQuestsMailUiAssertions() {}

    /** 返回 true 表示已经做完。每一步之间留几个 tick，让界面按正常节奏重新排版。 */
    static boolean run() {
        if (++waited < 6) return false;
        waited = 0;
        Step step = STEPS.get(index);
        try {
            if (chapter == null) prepare();
            step.check.run();
            if (step.done != null) ContactQuestsClientTestController.assertCase("client.mail_ui." + step.id, true, step.done);
            index++;
        } catch (Throwable error) {
            ContactQuestsClientTestController.assertCase("client.mail_ui." + step.id, false, "Step " + index + ": " + error);
            while (index < STEPS.size() && STEPS.get(index).id.equals(step.id)) index++;
        }
        if (index < STEPS.size()) return false;
        cleanUp();
        return true;
    }

    private static void prepare() {
        var file = ClientQuestFile.INSTANCE;
        chapter = new Chapter(file.newID(), file, file.getDefaultChapterGroup(), "cq_mail_ui_tmp");
        file.getDefaultChapterGroup().addChapter(chapter);
        var quest = new Quest(file.newID(), chapter);
        chapter.addQuest(quest);
        parcel = new ParcelTask(file.newID(), quest).setStackAndCount(new ItemStack(Items.DIAMOND), 2);
        parcel.setTargetAddressee(NPC);
        packet = new RedPacketTask(file.newID(), quest).setStackAndCount(new ItemStack(Items.GOLD_INGOT), 8);
        packet.setTargetAddressee(OTHER);
        card = new PostcardTask(file.newID(), quest);
        card.setTargetAddressee(NPC);
        card.setPostcardStyle("contact:stripes");
        card.setPostcardText("第一行\\n第二行");
        quest.addTask(parcel);
        quest.addTask(packet);
        quest.addTask(card);
        var items = Minecraft.getInstance().player.getInventory().items;
        for (ItemStack stack : items) inventory.add(stack.copy());
    }

    private static void cleanUp() {
        var mc = Minecraft.getInstance();
        var file = ClientQuestFile.INSTANCE;
        if (chapter != null) file.getDefaultChapterGroup().removeChapter(chapter);
        file.clearCachedData();
        for (int i = 0; i < inventory.size(); i++) mc.player.getInventory().setItem(i, inventory.get(i));
        inventory.clear();
        mc.setScreen(null);
        chapter = null;
        index = 0;
    }

    private static void editorFields() {
        var file = ClientQuestFile.INSTANCE;
        var quest = parcel.getQuest();
        for (QuestObjectBase object : List.of(parcel, packet, card, new ParcelReward(file.newID(), quest), new RedPacketReward(file.newID(), quest),
                new PostcardReward(file.newID(), quest), new ParcelRandomReward(file.newID(), quest), new ParcelChoiceReward(file.newID(), quest))) {
            String kind = object.getClass().getSimpleName();
            var ours = new ArrayList<ConfigValue<?>>();
            for (ConfigValue<?> field : fields(object).getValues()) if (field.getNameKey().replace("contact.quest", "contactquest").contains("contactquest")) ours.add(field);
            Collections.sort((List) ours);
            require(!ours.isEmpty() && ours.get(0) instanceof RecipientConfig, kind + " does not start with who the mail is for: " + names(ours));
            for (ConfigValue<?> field : ours) {
                require(I18n.exists(field.getNameKey()), kind + "." + field.id + " has no name");
                require(!field.getTooltip().isBlank(), kind + "." + field.id + " has no explanation");
                String shown = shown(field);
                require(!shown.contains("contactquest"), kind + "." + field.id + " shows a raw key: " + shown);
            }
        }
    }

    private static void defaultTitles() {
        String title = parcel.getTitle().getString();
        require(title.contains(NPC) && title.contains(new ItemStack(Items.DIAMOND).getHoverName().getString()) && title.contains("×2"), title);
        title = packet.getTitle().getString();
        require(title.contains(OTHER) && title.contains("×8"), title);
        title = card.getTitle().getString();
        require(title.contains(NPC) && title.contains(Component.translatable("tooltip.postcard.contact.stripes").getString()), title);
    }

    private static void slipNotes() throws Exception {
        var player = Minecraft.getInstance().player;
        for (int i = 0; i < player.getInventory().items.size(); i++) player.getInventory().setItem(i, ItemStack.EMPTY);
        var screen = new ValidParcelItemsScreen(parcel, new ArrayList<>(List.of(new ItemStack(Items.DIAMOND))));
        screen.openGui();
        String none = notes(screen);
        player.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("contact:envelope"))));
        String empty = notes(screen);
        player.getInventory().setItem(1, new ItemStack(Items.DIAMOND, 7));
        String ready = notes(screen);
        require(!none.equals(empty), "Missing stationery is not explained: " + none);
        require(empty.contains(text("contactquests.slip.no_items")), "Missing items are not explained: " + empty);
        require(ready.equals(text("contactquests.slip.in_bag", 7)), "Wrong amount: " + ready);
        Minecraft.getInstance().setScreen(null);
    }

    @SuppressWarnings("unchecked")
    private static void orderDeadline() throws Exception {
        var mc = Minecraft.getInstance();
        var quest = parcel.getQuest();
        var tags = (List<String>) read(quest, "tags");
        var required = ((IQuestExtension) (Object) quest).contactQuests$getRules().requiredTags;
        String before = quest.getSubtitle().getString();
        var texts = (IQuestExtension) (Object) quest;
        String locale = QuestObjectText.locale(quest.getQuestFile());
        var ready = new ItemStack(Items.DIAMOND, 7);
        mc.player.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("contact:envelope"))));
        mc.player.getInventory().setItem(1, ready);
        var screen = new ValidParcelItemsScreen(parcel, new ArrayList<>(List.of(new ItemStack(Items.DIAMOND))));
        try {
            // 离整点远一些：正好 25 小时的话，过一秒“1 天 1 小时”就变成“1 天”。
            for (String tag : List.of("cq_order_day_" + (mc.level.getDayTime() / 24_000 + 3), "cq_order_time_" + (System.currentTimeMillis() / 1000 + 91_800))) {
                tags.clear();
                tags.add(tag);
                quest.clearCachedData();
                String wanted = OrderMarks.note(quest, mc.level.getDayTime(), System.currentTimeMillis()).getString();
                screen.openGui();
                String shown = notes(screen);
                var tooltip = new TooltipList();
                parcel.addMouseOverText(tooltip, ClientQuestFile.INSTANCE.selfTeamData);
                // 剩余时间每秒都在变，只比较不会变的开头部分。
                String start = wanted.substring(0, 5);
                require(!wanted.contains("contactquests") && mc.font.width(wanted) <= 230, "The deadline does not fit on one line: " + wanted);
                require(quest.getSubtitle().getString().contains(start), "The quest book shows " + quest.getSubtitle().getString());
                require(shown.contains(start), "The slip shows " + shown);
                require(tooltip.getLines().stream().anyMatch(line -> line.getString().contains(start)), "The task icon does not show the deadline");
                // 多语言和存档里改过的副标题在这个版本单独存放，也要带上截止时间。
                texts.contactQuests$setSubtitleOverride(locale, "Own subtitle");
                String both = quest.getSubtitle().getString();
                require(both.startsWith("Own subtitle · ") && both.contains(start), "A translated subtitle hides the deadline: " + both);
                texts.contactQuests$setSubtitleOverride(locale, null);
            }
            required.add(OrderMarks.CLOSED);
            String closed = text("contactquests.order.closed");
            require(quest.getSubtitle().getString().contains(closed) && notes(screen).contains(closed), "A closed order looks open: " + quest.getSubtitle().getString() + " / " + notes(screen));
        } finally {
            tags.clear();
            required.clear();
            texts.contactQuests$setSubtitleOverride(locale, null);
            quest.clearCachedData();
            mc.setScreen(null);
        }
        require(quest.getSubtitle().getString().equals(before), "An ordinary quest shows a deadline: " + quest.getSubtitle().getString());
    }

    private static void openPicker() throws Exception {
        edit(parcel, RecipientConfig.class);
        var shown = titles(gui(RecipientSelectionScreen.class));
        require(shown.contains(NPC) && shown.contains(OTHER), "Used names are not listed: " + shown);
    }

    private static void pickKnownName() throws Exception {
        press(gui(RecipientSelectionScreen.class), OTHER);
        require(value.getValue().equals(OTHER) && current() == editor, "Choosing a used name did not return it to the editor: " + value.getValue());
        click(editor, value);
    }

    /** 打开后不点输入框，直接打字。 */
    private static void typeNewName() throws Exception {
        for (char typed : TYPED.toCharArray()) Minecraft.getInstance().screen.charTyped(typed, 0);
        var box = box();
        require(box.getText().equals(TYPED), "Typing right after opening the picker was lost: " + box.getText());
        require(box.ghostText.equals(text("contactquests.gui.search_or_new")), "The box does not say that a new name can be typed: " + box.ghostText);
    }

    private static TextBox box() {
        return ContactQuestsUiGallery.flatten(gui(RecipientSelectionScreen.class)).stream()
                .filter(TextBox.class::isInstance).map(TextBox.class::cast).findFirst().orElseThrow();
    }

    private static void type(String name) {
        var box = box();
        box.setText(name);
        box.onTextChanged();
    }

    private static void confirmTypedName() throws Exception {
        press(gui(RecipientSelectionScreen.class), text("gui.accept"));
        require(value.getValue().equals(TYPED + "甲") && current() == editor, "Confirm ignored the typed name: " + value.getValue());
        click(editor, value);
    }

    private static void enterTypedName() throws Exception {
        Minecraft.getInstance().screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        require(value.getValue().equals(TYPED) && current() == editor, "Enter ignored the typed name: " + value.getValue());
        click(editor, value);
    }

    /** 新建邮寄任务和奖励：选物品 → 设置 → 才真正建出来。 */
    private static void create(int kind) {
        created.clear();
        var quest = parcel.getQuest();
        switch (kind) {
            case 0 -> TaskRegistry.PARCEL.getGuiProvider().openCreationGui(editor, quest, created::add);
            case 1 -> TaskRegistry.RED_PACKET.getGuiProvider().openCreationGui(editor, quest, created::add);
            case 2 -> RewardRegistry.INSTANCE.getPARCEL().getGuiProvider().openCreationGui(editor, quest, created::add);
            default -> RewardRegistry.INSTANCE.getRED_PACKET().getGuiProvider().openCreationGui(editor, quest, created::add);
        }
    }

    private static void pickItem() {
        var screen = gui(SelectItemStackScreen.class);
        press(screen, new ItemStack(Items.GOLD_INGOT).getHoverName().getString());
        press(screen, text("gui.accept"));
        require(created.isEmpty() && gui(EditConfigScreen.class) != editor, "Picking the item skipped the settings: " + created);
    }

    private static void confirmNew() throws Exception {
        var screen = gui(EditConfigScreen.class);
        require(ContactQuestsUiGallery.flatten(screen).stream().anyMatch(w -> {
            try { return w.getClass().getSimpleName().equals("ConfigEntryButton") && read(w, "configValue") instanceof RecipientConfig; }
            catch (Exception error) { return false; }
        }), "The new object's settings have no recipient");
        press(screen, text("gui.accept"));
        require(created.size() == 1 && current() == editor, "Confirming the settings created " + created);
        ItemStack item = ItemStack.EMPTY;
        if (created.get(0) instanceof ParcelTask task) item = task.getItemStack();
        else if (created.get(0) instanceof RedPacketTask task) item = task.getItemStack();
        else if (created.get(0) instanceof ParcelReward reward) item = reward.getItem();
        else if (created.get(0) instanceof RedPacketReward reward) item = reward.getItem();
        require(item.is(Items.GOLD_INGOT), "The chosen item was lost: " + item);
    }

    private static void cancelNew() {
        press(gui(EditConfigScreen.class), text("gui.cancel"));
        require(created.isEmpty() && current() == editor, "Cancel still created " + created);
        Minecraft.getInstance().setScreen(null);
    }

    private static void useTypedName() throws Exception {
        var screen = gui(RecipientSelectionScreen.class);
        var shown = titles(screen);
        require(!shown.contains(NPC), "Typing did not filter the list: " + shown);
        press(screen, text("contactquests.gui.use_name", TYPED));
        require(value.getValue().equals(TYPED) && current() == editor, "The typed name was not used: " + value.getValue());
        click(editor, value);
    }

    private static void escapePicker() throws Exception {
        type(TYPED + "乙");
        Minecraft.getInstance().screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        require(value.getValue().equals(TYPED) && current() == editor, "One Esc should leave the picker and keep the name: " + value.getValue());
        click(editor, value);
    }

    private static void cancelPicker() throws Exception {
        press(gui(RecipientSelectionScreen.class), text("gui.cancel"));
        require(value.getValue().equals(TYPED) && current() == editor, "Cancel changed the recipient");
        Minecraft.getInstance().setScreen(null);
    }

    private static void openText() throws Exception {
        edit(card, PostcardTextConfig.class);
        var box = gui(PostcardTextScreen.class).getTextBox();
        require(box.getText().equals("第一行\n第二行"), "Stored line breaks are not shown as lines: " + box.getText());
    }

    private static void writeText() throws Exception {
        var screen = gui(PostcardTextScreen.class);
        var box = screen.getTextBox();
        Object field = read(box, "textField");
        require((Integer) read(field, "width") == box.getWidth() && box.getWidth() > screen.getWidth() / 3,
                "Text wraps at " + read(field, "width") + " in a box " + box.getWidth() + " wide");
        box.insertText("\n第三行");
        press(screen, text("contactquests.gui.placeholder.player"));
        press(screen, text("gui.done"));
        require(value.getValue().equals("第一行\\n第二行\\n第三行<player_name>") && current() == editor, "Saved text is wrong: " + value.getValue());
        click(editor, value);
    }

    private static void discardText() throws Exception {
        gui(PostcardTextScreen.class).getTextBox().insertText("不要保存");
        Minecraft.getInstance().screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        require(Minecraft.getInstance().screen instanceof ConfirmScreen, "Leaving with changes did not ask first");
    }

    private static void confirmDiscard() {
        var screen = Minecraft.getInstance().screen;
        var yes = screen.children().stream().filter(w -> w instanceof net.minecraft.client.gui.components.Button b
                && b.getMessage().getString().equals(text("gui.yes"))).map(w -> (net.minecraft.client.gui.components.Button) w).findFirst().orElseThrow();
        yes.onPress();
        require(!value.getValue().toString().contains("不要保存") && current() == editor, "Discarded text was kept: " + value.getValue());
        Minecraft.getInstance().setScreen(null);
    }

    private static void wheel() throws Exception {
        var screen = new MailLogScreen();
        screen.openGui();
        screen.getActiveButton().onClicked(MouseButton.LEFT);
        page(0);
        int[] turned = new int[5];
        for (int i = 0; i < turned.length; i++) {
            scroll(i < 3 ? -1 : 1);
            turned[i] = (Integer) read(screen, "page");
            page(turned[i]);
        }
        require(java.util.Arrays.equals(turned, new int[]{1, 2, 2, 1, 0}), "Pages turned to " + java.util.Arrays.toString(turned));
        scroll(1);
        require((Integer) read(screen, "page") == 0, "Scrolled before the first page");
        Minecraft.getInstance().setScreen(null);
    }

    private static void openContacts() {
        // 这些任务只存在于客户端，要能按 ID 找到才打得开。
        ContactQuestsTestUtil.refreshIndex(ClientQuestFile.INSTANCE);
        var screen = new MailLogScreen();
        screen.openGui();
        screen.getContactsButton().onClicked(MouseButton.LEFT);
    }

    static void search(String words) {
        var box = ContactQuestsUiGallery.flatten(gui(MailLogScreen.class)).stream()
                .filter(TextBox.class::isInstance).map(TextBox.class::cast).findFirst().orElseThrow();
        box.setText(words);
        box.onTextChanged();
    }

    @SuppressWarnings("unchecked")
    static List<ContactBook.Contact> contacts() throws Exception {
        Object book = read(gui(MailLogScreen.class), "book");
        var method = book.getClass().getMethod("contacts");
        method.setAccessible(true);
        return (List<ContactBook.Contact>) method.invoke(book);
    }

    private static void searchContacts() throws Exception {
        var names = contacts().stream().map(ContactBook.Contact::getName).toList();
        require(names.contains(NPC) && names.contains(OTHER), "People with open quests are missing: " + names);
        search(OTHER);
        require(contacts().size() == 1 && contacts().get(0).getWants().get(0).getRemaining() == 8, "Searching a name found " + contacts().size());
        search(new ItemStack(Items.DIAMOND).getHoverName().getString());
        require(contacts().stream().anyMatch(contact -> contact.getName().equals(NPC)), "Searching an item did not find who wants it");
        search("没有这个人");
        require(contacts().isEmpty(), "Searching an unknown name found someone");
        search(NPC);
        require(contacts().size() == 1 && contacts().get(0).getMissing() == 2, "Wrong wants for " + NPC);
    }

    private static void openContactQuest() throws Exception {
        var gui = gui(MailLogScreen.class);
        double x = gui.getX() + 60, y = gui.getY() + 58;
        gui.updateGui((int) x, (int) y, 0);
        Minecraft.getInstance().screen.mouseClicked(x, y, 0);
        var book = gui(QuestScreen.class);
        require(book.getViewedQuest() == parcel.getQuest(), "Clicking a contact opened another quest: " + book.getViewedQuest());
    }

    private static void contactsAreRemembered() throws Exception {
        Minecraft.getInstance().setScreen(null);
        var screen = new MailLogScreen();
        screen.openGui();
        require(read(screen, "view").toString().equals("CONTACTS"), "The last page was not remembered: " + read(screen, "view"));
        screen.getActiveButton().onClicked(MouseButton.LEFT);
        Minecraft.getInstance().setScreen(null);
    }

    static void scroll(double amount) {
        var screen = Minecraft.getInstance().screen;
        screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, amount);
    }

    private static void page(int number) {
        var row = new MailRecord(MailKind.TASK, MailState.TRANSIT, NPC, 1, 100, 0, Items.DIAMOND.getDescriptionId());
        ClientMailStatus.INSTANCE.receivePage(new MailPageMessage(ClientQuestFile.INSTANCE.selfTeamData.getTeamId(), false, number, 12, true,
                ClientMailStatus.INSTANCE.getClock(), Collections.nCopies(number == 2 ? 2 : 5, row)));
    }

    /** 用原生的编辑界面打开一个对象，再点开指定类型的那一项。 */
    private static void edit(QuestObjectBase object, Class<?> type) throws Exception {
        var group = fields(object);
        value = group.getValues().stream().filter(type::isInstance).findFirst().orElseThrow();
        while (group.getParent() != null) group = group.getParent();
        editor = new EditConfigScreen(group);
        editor.openGui();
        click(editor, value);
    }

    private static ConfigGroup fields(QuestObjectBase object) {
        var group = object.createSubGroup(new ConfigGroup("ftbquests", accepted -> { }));
        object.fillConfigGroup(group);
        return group;
    }

    private static void click(EditConfigScreen screen, ConfigValue<?> value) throws Exception {
        for (Widget widget : ContactQuestsUiGallery.flatten(screen)) {
            if (widget.getClass().getSimpleName().equals("ConfigEntryButton") && read(widget, "configValue") == value) {
                screen.updateGui(widget.getX() + 5, Math.max(20, widget.getY() + 2), 0);
                ((Button) widget).onClicked(MouseButton.LEFT);
                return;
            }
        }
        throw new IllegalStateException("Editor row is missing: " + value.id);
    }

    private static void press(BaseScreen screen, String title) {
        ContactQuestsUiGallery.flatten(screen).stream().filter(w -> w instanceof Button b && b.getTitle().getString().equals(title))
                .map(Button.class::cast).findFirst().orElseThrow(() -> new IllegalStateException("No button \"" + title + "\" in " + titles(screen)))
                .onClicked(MouseButton.LEFT);
    }

    private static List<String> titles(Panel panel) {
        return ContactQuestsUiGallery.flatten(panel).stream().filter(Button.class::isInstance).map(w -> w.getTitle().getString()).toList();
    }

    private static Object current() {
        return Minecraft.getInstance().screen instanceof IScreenWrapper wrapper ? wrapper.getGui() : null;
    }

    static <T> T gui(Class<T> type) {
        Object current = current();
        require(type.isInstance(current), "Expected " + type.getSimpleName() + " but found " + (current == null ? Minecraft.getInstance().screen : current.getClass().getSimpleName()));
        return type.cast(current);
    }

    private static String notes(BaseScreen screen) throws Exception {
        Method method = null;
        for (Class<?> type = screen.getClass(); method == null; type = type.getSuperclass()) {
            for (Method each : type.getDeclaredMethods()) if (each.getName().equals("notes") && !each.isBridge()) method = each;
        }
        method.setAccessible(true);
        var lines = new ArrayList<String>();
        for (Object note : (List<?>) method.invoke(screen, Minecraft.getInstance().player)) lines.add(((Component) read(note, "text")).getString());
        return String.join("|", lines);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String shown(ConfigValue field) { return field.getStringForGUI(field.getValue()).getString(); }

    private static List<String> names(List<ConfigValue<?>> values) { return values.stream().map(it -> it.id).toList(); }

    private static String text(String key, Object... values) { return Component.translatable(key, values).getString(); }

    static Object read(Object object, String name) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!field.getName().equals(name)) continue;
                field.setAccessible(true);
                return field.get(object);
            }
        }
        throw new NoSuchFieldException(object.getClass().getName() + "." + name);
    }

    static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
