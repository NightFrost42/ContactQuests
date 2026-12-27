package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.client.ClientMailStatus;
import com.creeperyang.contactquests.client.gui.ChoicePostcardScreen;
import com.creeperyang.contactquests.client.gui.ChoiceRewardScreen;
import com.creeperyang.contactquests.client.gui.ContactConfigScreen;
import com.creeperyang.contactquests.client.gui.MachineScreen;
import com.creeperyang.contactquests.client.gui.MailLogScreen;
import com.creeperyang.contactquests.client.gui.ParcelTagSelectionScreen;
import com.creeperyang.contactquests.client.gui.TagSelectionScreen;
import com.creeperyang.contactquests.config.TagConfig;
import com.creeperyang.contactquests.data.MailKind;
import com.creeperyang.contactquests.data.MailRecord;
import com.creeperyang.contactquests.data.MailState;
import com.creeperyang.contactquests.machine.DispatchStrategy;
import com.creeperyang.contactquests.machine.MachineMenu;
import com.creeperyang.contactquests.machine.MachineState;
import com.creeperyang.contactquests.machine.MachineStatus;
import com.creeperyang.contactquests.machine.MachineView;
import com.creeperyang.contactquests.network.ChoicePostcardMessage;
import com.creeperyang.contactquests.network.MailPageMessage;
import com.creeperyang.contactquests.network.TaskTransitMessage;
import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.QuestKeys;
import com.creeperyang.contactquests.quest.reward.ParcelChoiceReward;
import com.creeperyang.contactquests.quest.task.ContactTask;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.creeperyang.contactquests.registry.ModMachines;
import com.flechazo.contact.common.item.PostcardItem;
import com.google.gson.JsonObject;
import dev.ftb.mods.ftblibrary.config.StringConfig;
import dev.ftb.mods.ftblibrary.ui.BaseScreen;
import dev.ftb.mods.ftblibrary.ui.IScreenWrapper;
import dev.ftb.mods.ftblibrary.ui.Panel;
import dev.ftb.mods.ftblibrary.ui.Widget;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import dev.ftb.mods.ftbquests.quest.task.Task;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * 用固定的数据依次打开每个界面并截图，改界面前后各跑一次就能直接对比，文档截图也由它产生。
 * 步骤参数：prefix 文件名前缀，lang 语言，scale 界面缩放，width/height 窗口大小，pages 只看其中几页，light 换成浅色的任务书主题。
 */
final class ContactQuestsUiGallery {
    private static final String ROOT = "cqtest:gallery";
    /** 唯一没有界面的一页：两台机器在世界里的样子。 */
    private static final String WORLD = "machines_world";
    private static final String LETTER = """
            亲爱的会长：
            边境的雪已经化了，商队平安到达。
            铁料和口粮都已收下，请代我向大家问好。
            —— <player_name>""";

    private interface Page { void open() throws Exception; }
    private interface Spot { int[] find(BaseScreen gui); }

    private static final Map<String, Page> PAGES = new LinkedHashMap<>();
    /** 需要拍悬停提示的页，给出鼠标停在哪里；其余页鼠标移到角落。 */
    private static final Map<String, Spot> HOVER = new LinkedHashMap<>();
    private static CompletableFuture<?> server;
    private static List<String> pages;
    private static final List<ItemStack> inventory = new ArrayList<>();
    private static int stage, index, waited, missing, oldScale, oldWidth, oldHeight;
    private static BlockPos machines;
    private static boolean recent, empty;

    static {
        PAGES.put("quest_book", () -> {
            editing(false);
            var quest = task("supply").getQuest();
            ClientQuestFile.openGui(quest, false).viewQuest(quest);
        });
        PAGES.put("order_book", () -> {
            editing(false);
            var quest = task("order").getQuest();
            ClientQuestFile.openGui(quest, false).viewQuest(quest);
        });
        PAGES.put("order", () -> open("order"));
        PAGES.put("parcel", () -> open("supply"));
        PAGES.put("parcel_missing", () -> open("herbs"));
        PAGES.put("red_packet", () -> open("packet"));
        PAGES.put("postcard", () -> open("letter"));
        PAGES.put("choice", () -> new ChoiceRewardScreen(choice()).openGui());
        PAGES.put("choice_letter", () -> new ChoicePostcardScreen(new ChoicePostcardMessage(choice().id, "旅行商人",
                LETTER.replace("<player_name>", "Dev") + "\n我想要：金苹果 × 2", -1)).openGui());
        PAGES.put("mail_active", () -> mail(false, false));
        PAGES.put("mail_history", () -> mail(true, false));
        PAGES.put("mail_empty", () -> mail(false, true));
        PAGES.put("contacts", () -> contacts(""));
        PAGES.put("contacts_search", () -> contacts("老"));
        PAGES.put("contacts_no_match", () -> contacts("没有这个人"));
        PAGES.put("contacts_empty", () -> contacts(""));
        // 教程里写的是 8 个，配图跟着教程。打开后改回来，免得影响其他页。
        PAGES.put("edit_parcel", () -> {
            var parcel = (ParcelTask) task("supply");
            parcel.setCount(8);
            edit(parcel);
            parcel.setCount(64);
        });
        PAGES.put("edit_letter", () -> edit(task("letter")));
        PAGES.put("edit_reward", () -> edit(choice()));
        PAGES.put("select_tag", () -> {
            TagConfig.Companion.getSessionTags().addAll(List.of("旧地图", "guild_member", "协会正式成员"));
            new TagSelectionScreen(new StringConfig(), ok -> { }, List.of()).openGui();
        });
        PAGES.put("select_item_tag", () -> {
            var type = dev.ftb.mods.ftbquests.api.ItemFilterAdapter.class;
            var adapter = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) -> null);
            var book = ClientQuestFile.openGui(task("supply").getQuest(), false);
            var constructor = ParcelTagSelectionScreen.class.getConstructors()[0];
            ((BaseScreen) constructor.newInstance(new ItemStack(Items.IRON_INGOT).getTags().toList(), (ParcelTask) task("supply"), adapter, book)).openGui();
        });
        PAGES.put("settings", () -> Minecraft.getInstance().setScreen(new ContactConfigScreen(new TitleScreen())));
        PAGES.put("edit_text", () -> new com.creeperyang.contactquests.client.gui.PostcardTextScreen(LETTER, "contact:spring_day", text -> kotlin.Unit.INSTANCE).openGui());
        PAGES.put("select_recipient", () -> new com.creeperyang.contactquests.client.gui.RecipientSelectionScreen(new StringConfig(), ok -> { }).openGui());
        PAGES.put("select_style", () -> new com.creeperyang.contactquests.client.gui.PostcardStyleScreen(
                style -> style.isEmpty() ? Component.translatable("contactquest.postcard.any")
                        : com.creeperyang.contactquests.utils.PostcardUtils.INSTANCE.styleName(style), style -> kotlin.Unit.INSTANCE).openGui());
        PAGES.put("dispatcher", () -> dispatcher(false));
        PAGES.put("dispatcher_upgraded", () -> dispatcher(true));
        PAGES.put("dispatcher_notes", () -> dispatcher(true));
        PAGES.put("dispatcher_recipient", () -> new com.creeperyang.contactquests.client.gui.RecipientPicker(
                List.of("会长", "旅行商人", "老猎人", "药剂师", "铁匠"), "会长", name -> kotlin.Unit.INSTANCE).openGui());
        PAGES.put("collector", () -> server = onServer(player -> ContactQuestsMachineFixtures.collector(player.serverLevel(), machines).use(player)));
        PAGES.put(WORLD, () -> {
            Minecraft.getInstance().options.hideGui = true;
            server = onServer(player -> ContactQuestsMachineFixtures.scene(player, machines, true));
        });
        PAGES.put("parcel_hover", PAGES.get("parcel"));
        PAGES.put("mail_hover", PAGES.get("mail_active"));
        PAGES.put("choice_hover", PAGES.get("choice"));
        PAGES.put("contacts_hover", () -> contacts("会长"));
        PAGES.put("contacts_item_hover", PAGES.get("contacts_hover"));
        HOVER.put("parcel_hover", gui -> center(((com.creeperyang.contactquests.client.gui.BaseValidTaskScreen<?>) gui).getSubmitButton()));
        HOVER.put("mail_hover", gui -> new int[]{gui.getX() + 90, gui.getY() + 115});
        HOVER.put("choice_hover", gui -> center(((ChoiceRewardScreen) gui).getOptionButtons().get(1)));
        HOVER.put("contacts_hover", gui -> new int[]{gui.getX() + 60, gui.getY() + 58});
        HOVER.put("contacts_item_hover", gui -> new int[]{gui.getX() + 288, gui.getY() + 58});
    }

    private ContactQuestsUiGallery() {}

    private static int[] center(Widget widget) {
        return new int[]{widget.getX() + widget.getWidth() / 2, widget.getY() + widget.getHeight() / 2};
    }

    private static void hover() throws Exception {
        var spot = HOVER.get(pages.get(index));
        var screen = Minecraft.getInstance().screen;
        // 物品栏界面的左上角有任务书的按钮，鼠标停在那里会冒出它的提示。
        var away = screen instanceof AbstractContainerScreen<?> ? new int[]{screen.width / 2, screen.height - 1} : new int[]{0, 0};
        var at = spot != null && screen instanceof IScreenWrapper wrapper ? spot.find(wrapper.getGui()) : away;
        mouse(at[0], at[1]);
    }

    /** 返回 true 表示已经做完。 */
    static boolean run(JsonObject step) {
        var mc = Minecraft.getInstance();
        String prefix = step.get("prefix").getAsString();
        try {
            if (server != null) {
                if (!server.isDone()) return false;
                server.join();
                server = null;
            }
            feed();
            switch (stage) {
                case 0 -> {
                    pages = step.has("pages") ? step.getAsJsonArray("pages").asList().stream().map(it -> it.getAsString()).toList() : List.copyOf(PAGES.keySet());
                    index = waited = 0;
                    server = onServer(ContactQuestsUiGallery::prepare);
                    oldScale = mc.options.guiScale().get();
                    oldWidth = mc.getWindow().getWidth();
                    oldHeight = mc.getWindow().getHeight();
                    mc.options.guiScale().set(step.get("scale").getAsInt());
                    mc.getWindow().setWindowed(step.get("width").getAsInt(), step.get("height").getAsInt());
                    mc.resizeDisplay();
                    ContactQuestsLocalizationTests.setLanguage(step.get("lang").getAsString());
                    theme(step.has("light") && step.get("light").getAsBoolean());
                    stage = 1;
                }
                case 1 -> {
                    // 等任务、进度和物品都同步过来。
                    if (task("letter") == null || ClientQuestFile.INSTANCE.selfTeamData.getProgress(task("supply")) != 24
                            || !mc.player.getInventory().getItem(9).is(Items.IRON_INGOT)) {
                        if (++waited > 200) throw new IllegalStateException("The gallery quests did not arrive");
                        return false;
                    }
                    stage = 2;
                }
                case 2 -> {
                    mc.getToasts().clear();
                    PAGES.get(pages.get(index)).open();
                    waited = missing = 0;
                    stage = 3;
                }
                default -> {
                    // 打开界面时游戏会把鼠标移到中央，所以每个 tick 都重新放好。
                    // 由服务端打开的界面要等一会儿才出现。
                    if (mc.screen == null && ++missing < 100) return false;
                    hover();
                    if (++waited < 8) return false;
                    mc.getToasts().clear();
                    fits();
                    ContactQuestsClientTestController.screenshot(prefix + "-" + pages.get(index));
                    if (pages.get(index).equals(WORLD)) {
                        mc.options.hideGui = false;
                        server = onServer(player -> ContactQuestsMachineFixtures.scene(player, machines, false));
                    } else if (mc.player.containerMenu == mc.player.inventoryMenu) mc.setScreen(null);
                    else mc.player.closeContainer();
                    stage = 2;
                    if (++index == pages.size()) {
                        editing(true);
                        theme(false);
                        ContactQuestsLocalizationTests.setLanguage("restore");
                        mc.options.guiScale().set(oldScale);
                        mc.getWindow().setWindowed(oldWidth, oldHeight);
                        mc.resizeDisplay();
                        server = onServer(player -> {
                            for (int i = 0; i < inventory.size(); i++) player.getInventory().setItem(i, inventory.get(i));
                            inventory.clear();
                            ContactQuestsMachineFixtures.clear(player.serverLevel(), machines);
                            ContactQuestsMachineFixtures.mailbox(player, machines, false);
                            ServerQuestFile.INSTANCE.getOrCreateTeamData(player).setQuestPinned(player, supply(), false);
                            QuestGraphBatch.Companion.run(player.serverLevel(), false, batch -> {
                                batch.remove(ROOT);
                                return kotlin.Unit.INSTANCE;
                            });
                        });
                        stage = 0;
                        ContactQuestsClientTestController.assertCase("client.gallery." + prefix, true, "Opened and captured " + pages);
                        return true;
                    }
                }
            }
            return false;
        } catch (Throwable error) {
            String page = pages != null && index < pages.size() ? pages.get(index) : "prepare";
            ContactQuestsClientTestController.assertCase("client.gallery." + prefix, false, page + ": " + error);
            stage = 0;
            mc.options.hideGui = false;
            mc.setScreen(null);
            return true;
        }
    }

    /** 界面要完整地在窗口里，直接放在界面上的控件不能超出界面，也不能互相重叠。 */
    private static void fits() {
        var screen = Minecraft.getInstance().screen;
        if (screen == null && pages.get(index).equals(WORLD)) return;
        var boxes = new ArrayList<int[]>();
        int[] whole = {0, 0, screen.width, screen.height};
        if (screen instanceof IScreenWrapper wrapper) {
            var gui = wrapper.getGui();
            int[] frame = {gui.getX(), gui.getY(), gui.getX() + gui.getWidth(), gui.getY() + gui.getHeight()};
            inside(frame, whole, "window");
            if (!gui.getClass().getName().contains("contactquests")) return;
            whole = frame;
            for (Widget widget : gui.getWidgets()) {
                // 滚动条本来就贴在列表右侧的空位上。
                if (widget instanceof dev.ftb.mods.ftblibrary.ui.ScrollBar) continue;
                boxes.add(new int[]{widget.getX(), widget.getY(), widget.getX() + widget.getWidth(), widget.getY() + widget.getHeight()});
            }
        } else {
            for (var child : screen.children()) {
                // 任务书等模组会在容器界面的角落加自己的按钮，不归这里管。
                if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && widget.visible
                        && (!(screen instanceof AbstractContainerScreen<?>) || widget.getClass().getName().contains("contactquests"))) {
                    boxes.add(new int[]{widget.getX(), widget.getY(), widget.getX() + widget.getWidth(), widget.getY() + widget.getHeight()});
                }
            }
        }
        // 容器界面的格子也不能和按钮重叠，并且都在底图里。
        if (screen instanceof AbstractContainerScreen<?> container) {
            int left = container.getGuiLeft(), top = container.getGuiTop();
            int[] frame = {left, top, left + container.getXSize(), top + container.getYSize()};
            inside(frame, whole, "window");
            whole = frame;
            for (var slot : container.getMenu().slots) boxes.add(new int[]{left + slot.x - 1, top + slot.y - 1, left + slot.x + 17, top + slot.y + 17});
            if (container instanceof MachineScreen<?> machine) {
                boxes.add(machine.getTextArea());
                explains(machine);
            }
        }
        for (int i = 0; i < boxes.size(); i++) {
            int[] a = boxes.get(i);
            if (a[0] == a[2] || a[1] == a[3]) continue;
            inside(a, whole, "widget " + i);
            for (int[] b : boxes.subList(0, i)) {
                if (a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]) {
                    throw new IllegalStateException("Widgets overlap: " + java.util.Arrays.toString(a) + " and " + java.util.Arrays.toString(b));
                }
            }
        }
    }

    /** 机器停下的每种原因、任务名和跳过任务的提示，都要在界面上写完整，不用悬停。 */
    private static void explains(MachineScreen<?> machine) {
        var menu = machine.getMenu();
        var before = menu.getView();
        for (var state : MachineState.values()) {
            Object[] values = switch (state) {
                case WAITING -> new Object[]{"旅行商人", Component.translatable("item.minecraft.glow_berries"), 128};
                case UNKNOWN_RECIPIENT, AI_RECIPIENT, NOT_NEEDED -> new Object[]{"旅行商人"};
                case WRAPPING, GOODS -> new Object[]{12};
                default -> new Object[0];
            };
            for (String note : List.of("undecided", "personal")) {
                notes(menu, state, values, note);
                var rows = machine.getTextRows();
                if (rows.isEmpty() || rows.stream().anyMatch(row -> row.endsWith("...") || row.endsWith("…"))) {
                    throw new IllegalStateException("The machine screen cuts off " + state + " with " + note + ": " + rows);
                }
            }
        }
        menu.setView(before);
    }

    /** 换上一种情况的说明。会挑任务的几种情况带着任务名和一条补充。 */
    private static void notes(MachineMenu menu, MachineState state, Object[] values, String... notes) {
        var status = new MachineStatus(state, values);
        boolean chooses = List.of(MachineState.WAITING, MachineState.WRAPPING, MachineState.UNWANTED, MachineState.NO_TASK, MachineState.NO_PINNED).contains(state);
        if (chooses) for (String note : notes) status.note(note, 12);
        var lines = new ArrayList<Component>(List.of(status.text()));
        lines.addAll(status.getNotes());
        boolean named = state == MachineState.WAITING || state == MachineState.WRAPPING;
        menu.setView(new MachineView(lines, named ? supply() : 0, menu.getView().getRecipient(), menu.getView().getStrategy(), true, true));
    }

    private static void inside(int[] box, int[] outer, String name) {
        if (box[0] < outer[0] || box[1] < outer[1] || box[2] > outer[2] || box[3] > outer[3]) {
            throw new IllegalStateException(name + " " + java.util.Arrays.toString(box) + " is outside " + java.util.Arrays.toString(outer));
        }
    }

    /** 整合包常见的浅色主题；false 时恢复成默认主题。 */
    private static void theme(boolean light) throws Exception {
        dev.ftb.mods.ftbquests.quest.theme.ThemeLoader.loadTheme(Minecraft.getInstance().getResourceManager());
        if (!light) return;
        var theme = dev.ftb.mods.ftbquests.quest.theme.QuestTheme.getInstance();
        var defaults = theme.getClass().getDeclaredField("defaults");
        defaults.setAccessible(true);
        ((dev.ftb.mods.ftbquests.quest.theme.SelectorProperties) defaults.get(theme)).properties.putAll(Map.of(
                "background", "#F2E8D0", "text_color", "#3A2E20", "hover_text_color", "#8A4B10", "disabled_text_color", "#9A8F80",
                "widget_border", "#8A7A60", "widget_background", "#30805020", "text_box", "#D8CBAA", "quest_view_title", "#6A5A40"));
        theme.clearCache();
    }

    private static Task task(String name) {
        return ClientQuestFile.INSTANCE.getTask(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, ROOT + "/" + name + "/task"));
    }

    private static ParcelChoiceReward choice() {
        return (ParcelChoiceReward) ClientQuestFile.INSTANCE.getReward(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.REWARD, ROOT + "/supply/choice"));
    }

    private static void editing(boolean value) { ClientQuestFile.INSTANCE.setEditorPermission(value); }

    private static void open(String name) {
        editing(false);
        var task = (ContactTask) task(name);
        task.openTaskGui(task.getValidDisplayItems());
    }

    private static void edit(dev.ftb.mods.ftbquests.quest.QuestObjectBase object) {
        editing(true);
        object.onEditButtonClicked(() -> { });
        if (Minecraft.getInstance().screen instanceof IScreenWrapper wrapper) wrapper.getGui().refreshWidgets();
    }

    private static long supply() { return QuestKeys.INSTANCE.stableId(QuestKeys.Kind.QUEST, ROOT + "/supply"); }

    /** 正在凑货的寄件台。装升级的那一页只寄置顶的任务，不会把货物寄给别的测试任务。 */
    private static void dispatcher(boolean upgraded) {
        server = onServer(player -> {
            var machine = ContactQuestsMachineFixtures.dispatcher(player.serverLevel(), machines);
            var goods = machine.getInventory();
            goods.clearContent();
            machine.setRecipient("会长");
            machine.setStrategy(DispatchStrategy.PINNED, true);
            goods.setItem(0, new ItemStack(Items.IRON_INGOT, 20));
            goods.setItem(12, new ItemStack(item("envelope"), 12));
            goods.setItem(13, new ItemStack(item("wrapping_paper"), 30));
            if (upgraded) {
                goods.setItem(16, new ItemStack(ModMachines.INSTANCE.getDISPATCH_UPGRADE().get()));
                goods.setItem(4, new ItemStack(Items.GLOW_BERRIES, 10));
            }
            machine.use(player);
        });
    }

    private static void mail(boolean history, boolean none) {
        recent = history;
        empty = none;
        var screen = new MailLogScreen();
        screen.openGui();
        (history ? screen.getRecentButton() : screen.getActiveButton()).onClicked(dev.ftb.mods.ftblibrary.ui.input.MouseButton.LEFT);
    }

    private static void contacts(String words) {
        editing(false);
        var screen = new MailLogScreen();
        screen.openGui();
        screen.getContactsButton().onClicked(dev.ftb.mods.ftblibrary.ui.input.MouseButton.LEFT);
        flatten(screen).stream().filter(dev.ftb.mods.ftblibrary.ui.TextBox.class::isInstance).map(dev.ftb.mods.ftblibrary.ui.TextBox.class::cast).forEach(box -> {
            box.setText(words);
            box.onTextChanged();
        });
    }

    /** 世界里总有别的任务，清空已经整理好的名单，才能看到一个人都不认识时的样子。 */
    private static void forgetEveryone() {
        if (!(Minecraft.getInstance().screen instanceof IScreenWrapper wrapper) || !(wrapper.getGui() instanceof MailLogScreen screen)) return;
        try {
            var book = ContactQuestsMailUiAssertions.read(screen, "book");
            for (var entry : Map.of("shown", List.of(), "due", ClientMailStatus.INSTANCE.getClock() + 10).entrySet()) {
                var field = book.getClass().getDeclaredField(entry.getKey());
                field.setAccessible(true);
                field.set(book, entry.getValue());
            }
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }

    /** 每个 tick 都把固定的邮件数据送进客户端，盖过服务器的真实回答。 */
    private static void feed() {
        if (stage < 2 || ClientQuestFile.INSTANCE.selfTeamData == null) return;
        var status = ClientMailStatus.INSTANCE;
        var team = ClientQuestFile.INSTANCE.selfTeamData.getTeamId();
        status.update(new TaskTransitMessage(team, false, List.of(new TaskTransitMessage.Row(task("supply").id, 16, 900))));
        long now = status.getClock();
        var rows = new ArrayList<MailRecord>();
        if (!empty && !recent) {
            rows.add(row(MailKind.TASK, MailState.TRANSIT, "会长", 16, 900, 0, Items.IRON_INGOT));
            rows.add(row(MailKind.REWARD, MailState.UNBOUND, "老猎人", 1, 160, 0, null));
            rows.add(row(MailKind.REWARD, MailState.FULL, "一个名字特别特别长的旅行商人兼吟游诗人阁下", 1, 160, 0, null));
            rows.add(row(MailKind.CHOICE, MailState.CONFIRMING, "旅行商人", 1, 40, 0, null));
            rows.add(row(MailKind.TASK, MailState.LOCKED, "铁匠", 128, 1200, 0, Items.COPPER_INGOT));
        } else if (!empty) {
            rows.add(row(MailKind.TASK, MailState.DELIVERED, "会长", 24, 0, now - 1300, Items.IRON_INGOT));
            rows.add(row(MailKind.REWARD, MailState.DELIVERED, "老猎人", 1, 0, now - 5200, null));
            rows.add(row(MailKind.CHOICE, MailState.CONFIRMED, "旅行商人", 1, 0, now - 9400, null));
            rows.add(row(MailKind.NPC, MailState.DELIVERED, "林边的老猎人", 1, 0, now - 72000, null));
            rows.add(row(MailKind.TASK, MailState.CANCELLED, "铁匠", 3, 0, now - 90000, Items.COPPER_INGOT));
        }
        status.receivePage(new MailPageMessage(team, recent, 0, empty ? 0 : 12, true, now, rows));
        var met = List.of(row(MailKind.TASK, MailState.TRANSIT, "会长", 2, 0, now - 1300, null),
                row(MailKind.NPC, MailState.DELIVERED, "林边的老猎人", 0, 0, now - 72000, null),
                row(MailKind.TASK, MailState.FULL, "一个名字特别特别长的旅行商人兼吟游诗人阁下", 3, 0, now - 5200, null),
                row(MailKind.TASK, MailState.DELIVERED, "铁匠", 0, 0, now - 90000, null));
        status.receivePage(new MailPageMessage(team, true, com.creeperyang.contactquests.network.RequestMailPage.CONTACTS, met.size(), true, now, met));
        if (index < pages.size() && pages.get(index).equals("contacts_empty")) forgetEveryone();
        // 说明最长时的样子：两种跳过的任务都有。
        if (index < pages.size() && pages.get(index).equals("dispatcher_notes") && Minecraft.getInstance().screen instanceof MachineScreen<?> machine) {
            notes(machine.getMenu(), MachineState.WAITING, new Object[]{"会长", Component.translatable("item.minecraft.iron_ingot"), 20}, "undecided", "personal");
        }
    }

    private static MailRecord row(MailKind kind, MailState state, String peer, long amount, int ticks, long time, net.minecraft.world.item.Item item) {
        return new MailRecord(kind, state, peer, amount, ticks, time, item == null ? "" : item.getDescriptionId());
    }

    /** 让界面以为鼠标停在这里（界面坐标）。 */
    static void mouse(double x, double y) throws Exception {
        var mc = Minecraft.getInstance();
        for (var entry : Map.of("xpos", x, "ypos", y).entrySet()) {
            var field = MouseHandler.class.getDeclaredField(entry.getKey());
            field.setAccessible(true);
            field.setDouble(mc.mouseHandler, entry.getValue() * mc.getWindow().getGuiScale());
        }
    }

    private interface Action { void run(ServerPlayer player) throws Exception; }

    private static CompletableFuture<Void> onServer(Action action) {
        var server = ServerQuestFile.INSTANCE.server;
        return server.submit(() -> {
            try {
                action.run(server.getPlayerList().getPlayers().get(0));
                return null;
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        });
    }

    private static Map<String, Object> mailTask(String name, String type, String npc, Object... values) {
        var map = new LinkedHashMap<String, Object>(Map.of("key", ROOT + "/" + name + "/task", "type", type, "npc", npc));
        for (int i = 0; i < values.length; i += 2) map.put((String) values[i], values[i + 1]);
        return map;
    }

    private static void prepare(ServerPlayer player) {
        QuestGraphBatch.Companion.run(player.serverLevel(), false, batch -> {
            batch.chapter(ROOT, Map.of("title", "冒险者协会", "icon", "minecraft:bell"));
            batch.quest(ROOT, ROOT + "/supply", Map.of("title", "边境补给", "subtitle", "商队三天后出发", "icon", "contact:parcel",
                    "description", List.of("把物资寄给会长，由商队送往边境。"),
                    "tasks", List.of(
                            mailTask("supply", "parcel", "会长", "item", "minecraft:iron_ingot", "count", 64),
                            mailTask("bulk", "parcel", "会长", "item", "minecraft:wheat", "count", 1_000_000_000),
                            mailTask("packet", "red_packet", "老猎人", "item", "minecraft:gold_ingot", "count", 8, "blessing", "新年快乐"),
                            mailTask("letter", "postcard", "会长", "style", "contact:stripes", "text", LETTER),
                            mailTask("herbs", "parcel", "药剂师", "item", "minecraft:glow_berries", "count", 32)),
                    "rewards", List.of(
                            Map.of("key", ROOT + "/supply/choice", "type", "parcel_choice", "npc", "旅行商人", "tableData", Map.of("rewards", List.of(
                                    Map.of("item", "minecraft:diamond", "count", 1), Map.of("item", "minecraft:golden_apple", "count", 2),
                                    Map.of("item", "minecraft:experience_bottle", "count", 16), Map.of("item", "minecraft:name_tag", "count", 1),
                                    Map.of("item", "minecraft:ender_pearl", "count", 8)))),
                            Map.of("key", ROOT + "/supply/item", "type", "parcel", "npc", "会长", "item", "minecraft:emerald", "count", 32),
                            Map.of("key", ROOT + "/supply/packet", "type", "red_packet", "npc", "老猎人", "item", "minecraft:gold_nugget", "count", 16),
                            Map.of("key", ROOT + "/supply/card", "type", "postcard", "npc", "会长", "text", "多谢！"))));
            // 轮换订单的截止时间；多留半分钟，截图里的分钟数就不会变。
            batch.quest(ROOT, ROOT + "/order", Map.of("title", "丰收节的南瓜派", "subtitle", "杂货店今天要办宴会", "icon", "minecraft:pumpkin_pie",
                    "x", 2, "y", 0, "tags", List.of("cq_order_time_" + (System.currentTimeMillis() / 1000 + 5 * 3600 + 30 * 60 + 30)),
                    "tasks", List.of(mailTask("order", "parcel", "杂货店老板", "item", "minecraft:pumpkin_pie", "count", 8)),
                    "rewards", List.of(Map.of("key", ROOT + "/order/item", "type", "parcel", "npc", "杂货店老板", "item", "minecraft:emerald", "count", 4))));
            return kotlin.Unit.INSTANCE;
        });
        var file = ServerQuestFile.INSTANCE;
        var data = file.getOrCreateTeamData(player);
        data.setProgress(file.getTask(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, ROOT + "/supply/task")), 24);
        data.setQuestPinned(player, supply(), true);
        machines = ContactQuestsMachineFixtures.build(player);
        ContactQuestsMachineFixtures.mailbox(player, machines, true, new ItemStack(Items.EMERALD, 32), new ItemStack(Items.GOLDEN_APPLE, 2), new ItemStack(Items.NAME_TAG));
        var items = player.getInventory().items;
        inventory.clear();
        for (int i = 0; i < items.size(); i++) {
            inventory.add(items.get(i).copy());
            items.set(i, ItemStack.EMPTY);
        }
        items.set(9, new ItemStack(Items.IRON_INGOT, 40));
        items.set(10, new ItemStack(Items.GOLD_INGOT, 12));
        items.set(11, new ItemStack(item("envelope"), 4));
        items.set(12, new ItemStack(item("red_packet_envelope"), 2));
        items.set(13, PostcardItem.getPostcard(ResourceLocation.parse("contact:stripes"), false));
        player.inventoryMenu.broadcastFullState();
    }

    private static net.minecraft.world.item.Item item(String path) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse("contact:" + path));
    }

    static List<Widget> flatten(Panel panel) {
        var widgets = new ArrayList<Widget>();
        for (Widget widget : panel.getWidgets()) {
            widgets.add(widget);
            if (widget instanceof Panel child) widgets.addAll(flatten(child));
        }
        return widgets;
    }
}
