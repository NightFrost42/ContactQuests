package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.client.gui.CollectorScreen;
import com.creeperyang.contactquests.client.gui.DispatcherScreen;
import com.creeperyang.contactquests.client.gui.RecipientPicker;
import com.creeperyang.contactquests.quest.QuestKeys;
import com.creeperyang.contactquests.machine.DispatchStrategy;
import com.creeperyang.contactquests.registry.ModMachines;
import com.flechazo.contact.common.registry.ItemRegistry;
import dev.ftb.mods.ftblibrary.ui.Button;
import dev.ftb.mods.ftblibrary.ui.IScreenWrapper;
import dev.ftb.mods.ftblibrary.ui.input.MouseButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 真实客户端操作一遍寄件台和取件台：选收件人、放材料和货物、装升级、切换策略、凑齐再寄、取出货物。
 * 只读客户端自己的界面，服务端的部分用命令完成，所以单机和独立服务器都能跑。
 */
final class ContactQuestsMachineClientAssertions {
    private static final int ENVELOPES = 12, PAPER = 13;
    private static int step, waited;
    private static String current = "recipient";

    private ContactQuestsMachineClientAssertions() {}

    /** 返回 true 表示已经做完。 */
    static boolean run() {
        try {
            String missing = advance();
            if (missing == null) {
                step++;
                waited = 0;
                return step > 15;
            }
            if (++waited > 200) throw new IllegalStateException("Step " + step + ": " + missing + "; " + state());
            return false;
        } catch (Throwable error) {
            ContactQuestsClientTestController.assertCase("client.machines." + current, false, error.toString());
            Minecraft.getInstance().setScreen(null);
            return true;
        }
    }

    /** 做一步；返回 null 表示这一步完成，否则说明还在等什么。 */
    private static String advance() {
        var mc = Minecraft.getInstance();
        switch (step) {
            case 0 -> command("prepare");
            case 1 -> {
                if (dispatcher() == null || find(ContactQuestsMachineFixtures.SECOND_GOODS, 3) < 0 || waited < 5) return "the dispatcher screen";
                require(!dispatcher().getStrategyButton().visible && !dispatcher().getCompleteButton().visible, "The upgrade buttons show without an upgrade");
                click(dispatcher().getRecipientButton(), 0);
                require(mc.screen instanceof IScreenWrapper wrapper && wrapper.getGui() instanceof RecipientPicker, "The recipient button did not open the list");
            }
            case 2 -> {
                var name = ContactQuestsUiGallery.flatten(((IScreenWrapper) mc.screen).getGui()).stream()
                        .filter(it -> it instanceof Button && it.getTitle().getString().equals(ContactQuestsMachineFixtures.FIRST)).findFirst();
                if (name.isEmpty()) return "the recipient in the list";
                ((Button) name.get()).onClicked(MouseButton.LEFT);
            }
            case 3 -> {
                if (dispatcher() == null || !dispatcher().getMenu().getView().getRecipient().equals(ContactQuestsMachineFixtures.FIRST)
                        || !dispatcher().getRecipientButton().getMessage().getString().contains(ContactQuestsMachineFixtures.FIRST)) return "the chosen recipient";
                pass("A recipient picked from the list comes back to the same open dispatcher");
                current = "materials";
                move(ItemRegistry.ENVELOPE.get(), 2);
                move(ItemRegistry.WRAPPING_PAPER.get(), 2);
                require(slot(ENVELOPES).getCount() == 2 && slot(PAPER).getCount() == 2, "Wrapping went to the wrong slots: " + state());
                move(ContactQuestsMachineFixtures.FIRST_GOODS, 20);
            }
            case 4 -> {
                if (slot(ENVELOPES).getCount() != 1 || goods(ContactQuestsMachineFixtures.FIRST_GOODS) != 0) return "the goods to be mailed";
                pass("Shift-clicked goods were mailed at once and used one envelope");
                current = "strategy";
                move(ModMachines.INSTANCE.getDISPATCH_UPGRADE().get(), 1);
            }
            case 5 -> {
                if (!dispatcher().getStrategyButton().visible || !dispatcher().getCompleteButton().visible) return "the upgrade buttons";
                click(dispatcher().getStrategyButton(), 0);
            }
            case 6 -> {
                if (strategy() != DispatchStrategy.FASTEST) return "the next strategy";
                click(dispatcher().getStrategyButton(), 1);
            }
            case 7 -> {
                if (strategy() != DispatchStrategy.BOOK) return "the previous strategy";
                click(dispatcher().getStrategyButton(), 0);
            }
            case 8 -> {
                if (strategy() != DispatchStrategy.FASTEST) return "the next strategy";
                click(dispatcher().getStrategyButton(), 0);
            }
            case 9 -> {
                if (strategy() != DispatchStrategy.ROTATE) return "taking turns";
                click(dispatcher().getCompleteButton(), 0);
            }
            case 10 -> {
                if (!dispatcher().getMenu().getView().getOnlyComplete()) return "waiting for whole tasks";
                pass("Left and right clicks change the strategy, and the switch turns on");
                current = "complete_only";
                move(ContactQuestsMachineFixtures.SECOND_GOODS, 5);
            }
            case 11 -> {
                if (waited < 45) return "some time";
                var view = dispatcher().getMenu().getView();
                require(goods(ContactQuestsMachineFixtures.SECOND_GOODS) == 5 && slot(ENVELOPES).getCount() == 1, "Five of eight were mailed although only whole tasks should be: " + state());
                require(view.getQuest() == QuestKeys.INSTANCE.stableId(QuestKeys.Kind.QUEST, ContactQuestsMachineFixtures.ROOT + "/second")
                        && view.getLines().getFirst().getString().contains("3"), "The screen does not say what is missing: " + state());
                ContactQuestsClientTestController.screenshot("dispatcher-waiting");
                move(ContactQuestsMachineFixtures.SECOND_GOODS, 3);
            }
            case 12 -> {
                if (goods(ContactQuestsMachineFixtures.SECOND_GOODS) != 0 || !slot(ENVELOPES).isEmpty()) return "the whole task to be mailed";
                pass("The dispatcher named the missing three and mailed all eight once they arrived");
                current = "collector";
                command("collector");
            }
            case 13 -> {
                if (!(mc.screen instanceof CollectorScreen) || slot(0).getCount() != 5 || find(Items.GOLD_NUGGET, 3) < 0) return "the collector screen";
                quickMove(0);
                mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, 0, 0, ClickType.PICKUP, mc.player);
                quickMove(find(Items.GOLD_NUGGET, 3));
            }
            case 14 -> {
                if (waited < 10) return "some time";
                require(slot(0).getCount() == 5 && find(Items.GOLD_NUGGET, 5) < 0 && find(Items.GOLD_NUGGET, 3) >= 0 && mc.player.containerMenu.getCarried().isEmpty(),
                        "A click moved something between the collector and the inventory: " + slot(0) + " " + mc.player.containerMenu.getCarried());
                ContactQuestsClientTestController.screenshot("collector-view");
                command("take");
            }
            case 15 -> {
                if (slot(0).getCount() != 1) return "the screen to follow the mailbox";
                pass("The collector shows the goods in the mailbox, lets nobody click them away, and follows the machine that takes them");
                mc.player.closeContainer();
                command("verify");
            }
            default -> { }
        }
        return null;
    }

    private static DispatcherScreen dispatcher() { return Minecraft.getInstance().screen instanceof DispatcherScreen screen ? screen : null; }
    private static DispatchStrategy strategy() { return dispatcher().getMenu().getView().getStrategy(); }
    private static ItemStack slot(int slot) { return Minecraft.getInstance().player.containerMenu.getSlot(slot).getItem(); }
    private static int goods(Item item) { return java.util.stream.IntStream.range(0, 12).mapToObj(ContactQuestsMachineClientAssertions::slot).filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum(); }
    private static void command(String phase) { Minecraft.getInstance().player.connection.sendCommand("contactquests_test mail_machines " + phase); }

    private static int find(Item item, int count) {
        var player = Minecraft.getInstance().player;
        return player.containerMenu.slots.stream().filter(s -> s.container == player.getInventory() && s.getItem().is(item) && s.getItem().getCount() == count)
                .mapToInt(s -> s.index).findFirst().orElse(-1);
    }

    private static void move(Item item, int count) {
        int slot = find(item, count);
        require(slot >= 0, "The inventory has no " + count + " " + item);
        quickMove(slot);
    }

    private static void quickMove(int slot) {
        var mc = Minecraft.getInstance();
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, slot, 0, ClickType.QUICK_MOVE, mc.player);
    }

    /** 和玩家点鼠标走同一条路。 */
    private static void click(AbstractWidget widget, int button) {
        var screen = Minecraft.getInstance().screen;
        double x = widget.getX() + widget.getWidth() / 2.0, y = widget.getY() + widget.getHeight() / 2.0;
        require(screen.mouseClicked(x, y, button), "Nothing took the click on " + widget.getMessage().getString());
        screen.mouseReleased(x, y, button);
    }

    private static String state() {
        if (!(Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> screen)) return "screen " + Minecraft.getInstance().screen;
        var result = new StringBuilder("items " + screen.getMenu().slots.stream().filter(net.minecraft.world.inventory.Slot::hasItem).map(s -> s.index + "=" + s.getItem()).toList());
        if (screen instanceof DispatcherScreen machine) {
            var view = machine.getMenu().getView();
            result.append(", ").append(view.getStrategy()).append(", whole ").append(view.getOnlyComplete()).append(", ").append(view.getRecipient())
                    .append(", ").append(view.getLines().stream().map(net.minecraft.network.chat.Component::getString).toList());
        }
        return result.toString();
    }

    private static void pass(String detail) { ContactQuestsClientTestController.assertCase("client.machines." + current, true, detail); }

    private static void require(boolean condition, String problem) {
        if (!condition) throw new IllegalStateException("Step " + step + ": " + problem);
    }
}
