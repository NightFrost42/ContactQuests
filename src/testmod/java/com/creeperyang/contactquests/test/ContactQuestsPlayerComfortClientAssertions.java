package com.creeperyang.contactquests.test;

import com.creeperyang.contactquests.client.ClientMailStatus;
import com.creeperyang.contactquests.client.ContactQuestsClient;
import com.creeperyang.contactquests.client.gui.MailLogScreen;
import com.creeperyang.contactquests.client.util.RecipientFiller;
import com.creeperyang.contactquests.config.ContactClientConfig;
import com.creeperyang.contactquests.config.NpcConfigManager;
import com.creeperyang.contactquests.data.RewardDeliverySavedData;
import com.creeperyang.contactquests.mailbox.MailArrivals;
import com.creeperyang.contactquests.mailbox.TeamMailHelper;
import com.creeperyang.contactquests.quest.QuestGraphBatch;
import com.creeperyang.contactquests.quest.QuestKeys;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.flechazo.contact.client.gui.screen.NewMailToast;
import com.flechazo.contact.client.gui.screen.PostboxScreen;
import com.flechazo.contact.common.item.ParcelItem;
import com.flechazo.contact.common.screenhandler.PostboxScreenHandler;
import com.flechazo.contact.platform.PlatformHelper;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ftb.mods.ftblibrary.util.client.ClientUtils;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import net.minecraft.core.GlobalPos;

/**
 * 真实客户端走一遍玩家会感觉到的改动：邮筒自动填收件人、来信提示与声音、线索文字、邮件记录快捷键。
 * 每一步都等真实界面和服务器更新，等不到就写明停在哪一步。
 */
@EventBusSubscriber(modid = ContactQuestsTestMod.MOD_ID, value = Dist.CLIENT)
final class ContactQuestsPlayerComfortClientAssertions {
    private static final String ROOT = "cqtest:comfort";
    private static final String A = "会长", B = "老猎人", C = "铁匠";
    private static final InputConstants.Key TEST_KEY = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F9);

    private static int step, waited, bells, seen;
    private static CompletableFuture<?> server;
    private static final List<ItemStack> inventory = new ArrayList<>();
    private static String current = "prepare";

    private ContactQuestsPlayerComfortClientAssertions() {}

    @SubscribeEvent
    public static void onSound(PlaySoundEvent event) {
        if (event.getName().equals("block.note_block.bell")) bells++;
    }

    /** 返回 true 表示已经做完。 */
    static boolean run() {
        try {
            if (server != null) {
                if (!server.isDone()) return false;
                server.join();
                server = null;
            }
            String missing = advance();
            if (missing == null) {
                step++;
                waited = 0;
                return step > 22;
            }
            if (++waited > 100) throw new IllegalStateException("Step " + step + ": " + missing);
            return false;
        } catch (Throwable error) {
            ContactQuestsClientTestController.assertCase("client.comfort." + current, false, error.toString());
            ContactClientConfig.INSTANCE.getFillRecipient().set(true);
            ContactClientConfig.INSTANCE.getMailSound().set(true);
            Minecraft.getInstance().setScreen(null);
            return true;
        }
    }

    /** 做一步；返回 null 表示这一步完成，否则说明还在等什么。 */
    private static String advance() throws Exception {
        var mc = Minecraft.getInstance();
        switch (step) {
            case 0 -> server = onServer(ContactQuestsPlayerComfortClientAssertions::prepare);
            case 1 -> {
                if (task("a") == null || find(Items.ECHO_SHARD, 64, mc.player.inventoryMenu.slots.size()) < 0) return "quests and parcels";
                current = "recipient_filled";
                RecipientFiller.INSTANCE.clear();
                RecipientFiller.INSTANCE.remember(task("a"));
                RecipientFiller.INSTANCE.remember(task("b"));
                mc.player.connection.sendCommand("contactquests_test open_postbox");
            }
            case 2 -> {
                if (menu() == null) return "postbox";
                place(Items.ECHO_SHARD, 64);
            }
            case 3 -> {
                if (!A.equals(name()) || waited < 5) return "recipient " + A + ", got " + state();
                require(box().getValue().equals(A) && RecipientFiller.INSTANCE.getOptions().equals(List.of(A, B)) && tags().size() == 2, state());
                require(!A.equals(mc.keyboardHandler.getClipboard()), "The clipboard was replaced with the recipient");
                ContactQuestsClientTestController.screenshot("postbox-recipient-names");
                place(Items.ECHO_SHARD, 4);
            }
            case 4 -> {
                if (!B.equals(name())) return "recipient " + B + ", got " + state();
                pass("The parcel lying in the postbox decides the recipient: 64 for the first task, 4 for the second");
                current = "recipient_choice";
                click(A);
                require(A.equals(name()), "Clicking a name did not fill it in: " + state());
                click(B);
                require(B.equals(name()) && box().getValue().equals(B), "Clicking the other name did not switch: " + state());
                place(Items.DIRT, 1);
            }
            case 5 -> {
                if (waited < 5) return "a few ticks";
                require(name().isEmpty() && box().getValue().isEmpty() && RecipientFiller.INSTANCE.getOptions().isEmpty(),
                        "A personal parcel kept the recipient of a quest parcel: " + state());
                place(Items.NAUTILUS_SHELL, 2);
            }
            case 6 -> {
                if (waited < 5) return "a few ticks";
                require(name().isEmpty() && RecipientFiller.INSTANCE.getOptions().equals(List.of(C)) && tags().size() == 1,
                        "A parcel packed by hand should only offer the name: " + state());
                box().setValue("Friend");
                place(Items.ECHO_SHARD, 64);
            }
            case 7 -> {
                if (waited < 5) return "a few ticks";
                require("Friend".equals(name()) && tags().size() == 2, "A name typed by the player was replaced: " + state());
                pass("Names can be clicked, are offered for hand packed parcels, and never replace what the player typed");
                current = "recipient_switch";
                box().setValue("");
                ContactClientConfig.INSTANCE.getFillRecipient().set(false);
                place(Items.ECHO_SHARD, 4);
            }
            case 8 -> {
                if (waited < 5) return "a few ticks";
                require(name().isEmpty() && tags().isEmpty(), "Turned off, but a recipient was filled in or offered: " + state());
                ContactClientConfig.INSTANCE.getFillRecipient().set(true);
            }
            case 9 -> {
                if (!B.equals(name())) return "recipient after turning it on, got " + state();
                pass("The client option turns filling and suggestions off and on again");
                current = "recipient_after_send";
                place(Items.ECHO_SHARD, 64);
            }
            case 10 -> { return send(A, "a"); }
            case 11 -> { return sent("a"); }
            case 12 -> place(Items.ECHO_SHARD, 4);
            case 13 -> { return send(B, "b"); }
            case 14 -> { return sent("b"); }
            case 15 -> place(Items.ECHO_SHARD, 4);
            case 16 -> {
                if (waited < 5) return "a few ticks";
                require(name().isEmpty() && RecipientFiller.INSTANCE.getOptions().isEmpty(), "Mail nobody needs any more was addressed: " + state());
                pass("Two parcels were sent to two people without typing; a third one that nobody needs stays without a name");
                mc.player.closeContainer();
                server = onServer(player -> {
                    for (int i = 0; i < inventory.size(); i++) player.getInventory().setItem(i, inventory.get(i));
                    player.inventoryMenu.broadcastFullState();
                    QuestGraphBatch.Companion.run(player.serverLevel(), false, batch -> {
                        batch.remove(ROOT);
                        return kotlin.Unit.INSTANCE;
                    });
                });
            }
            case 17 -> {
                current = "mail_notice";
                mc.getToasts().clear();
                notices(List.of(A, A, B));
            }
            case 18 -> {
                if (received(MailArrivals.ARRIVED_MANY).isEmpty() || waited < 20) return "announcement";
                var messages = received(MailArrivals.ARRIVED_MANY);
                String text = messages.getFirst().getString();
                require(messages.size() == 1 && received(MailArrivals.ARRIVED).isEmpty() && text.contains(A) && text.contains(B) && text.contains("3"),
                        "Three letters arriving together should be one message: " + messages);
                require(bells == (sound() ? 1 : 0), "Bell rang " + bells + " times");
                require(popups() == 1, "Three letters arriving together should show Contact's popup once, showed " + popups());
                pass("Three letters: one message naming both senders, one bell (sound device: " + sound() + ") and Contact's own popup: " + text);
                current = "mail_sound_off";
                ContactClientConfig.INSTANCE.getMailSound().set(false);
                notices(List.of(A));
            }
            case 19 -> {
                if (received(MailArrivals.ARRIVED).isEmpty() || waited < 20) return "announcement";
                require(bells == 0, "The bell rang although it is turned off");
                ContactClientConfig.INSTANCE.getMailSound().set(true);
                pass("The client option silences the bell but keeps the message");
                current = "clue_names";
                seen = ContactQuestsClientTestController.receivedSystemMessages.size();
                server = onServer(player -> {
                    for (var tags : List.of(List.of("cq_internal"), List.of("cqtest_named", "cq_internal"))) {
                        var args = new ArrayList<Object>(List.of(String.join(", ", tags)));
                        args.addAll(tags);
                        player.sendSystemMessage(Component.translatable("contactquests.message.tags_unlocked", args.toArray()));
                    }
                });
            }
            case 20 -> {
                var all = ContactQuestsClientTestController.receivedSystemMessages;
                if (all.size() < seen + 2) return "two messages";
                boolean editing = ClientQuestFile.canClientPlayerEdit();
                String unnamed = all.get(seen).getString(), named = all.get(seen + 1).getString();
                String title = Component.translatable("contactquests.tag.cqtest_named").getString();
                require(!title.contains("cqtest_named") && named.contains(title) && unnamed.contains("cq_internal") == editing
                        && named.contains("cq_internal") == editing, "Clue messages: " + unnamed + " / " + named + "; editing=" + editing);
                pass("Clues are shown by the name in the language file; internal names only while editing (" + editing + "): " + unnamed + " / " + named);
                current = "mail_log_key";
                require(ContactQuestsClient.INSTANCE.getMailLogKey().isUnbound(), "The key is taken by default");
                mc.setScreen(null);
                ContactQuestsClient.INSTANCE.getMailLogKey().setKey(TEST_KEY);
                KeyMapping.resetMapping();
                KeyMapping.click(TEST_KEY);
            }
            case 21 -> {
                if (ClientUtils.getCurrentGuiAs(MailLogScreen.class) == null) return "mail log";
            }
            case 22 -> {
                ContactQuestsClient.INSTANCE.getMailLogKey().setKey(InputConstants.UNKNOWN);
                KeyMapping.resetMapping();
                ClientUtils.getCurrentGuiAs(MailLogScreen.class).onBack();
                require(mc.screen == null, "Leaving the mail log opened by a key should return to the game");
                pass("The key is unbound by default and opens the mail log; Back returns to the game");
            }
            default -> { }
        }
        return null;
    }

    /** Contact 的新邮件弹窗，正在显示的和排队的都算。 */
    private static int popups() throws Exception {
        var toasts = Minecraft.getInstance().getToasts();
        int count = 0;
        for (String name : List.of("visible", "queued")) {
            var field = toasts.getClass().getDeclaredField(name);
            field.setAccessible(true);
            for (Object shown : (Iterable<?>) field.get(toasts)) {
                if (!(shown instanceof Toast)) {
                    var get = shown.getClass().getDeclaredMethod("getToast");
                    get.setAccessible(true);
                    shown = get.invoke(shown);
                }
                if (shown instanceof NewMailToast) count++;
            }
        }
        return count;
    }

    /** 真的投进队伍邮箱：单人队伍和玩家编号相同，Contact 自己也会为它弹提示。第一封走奖励投递，其余直接寄到。 */
    private static void notices(List<String> senders) {
        bells = 0;
        seen = ContactQuestsClientTestController.receivedSystemMessages.size();
        server = onServer(player -> {
            var team = FTBTeamsAPI.api().getManager().getTeamForPlayer(player).orElseThrow().getId();
            MailArrivals.INSTANCE.clear();
            var mailbox = PlatformHelper.getMailboxContents(team);
            var place = GlobalPos.of(player.level().dimension(), player.blockPosition());
            boolean borrowed = PlatformHelper.getMailboxPos(team) == null;
            if (borrowed) PlatformHelper.setMailboxData(team, place.dimension(), place.pos());
            var before = new ArrayList<ItemStack>();
            for (int i = 0; i < mailbox.getContainerSize(); i++) before.add(mailbox.getItem(i));
            try {
                var reward = new RewardDeliverySavedData();
                reward.addPendingReward(UUID.randomUUID(), new ItemStack(Items.PAPER), 0, senders.get(0), team);
                reward.tick(player.server.overworld());
                for (String sender : senders.subList(1, senders.size())) {
                    require(TeamMailHelper.INSTANCE.sendParcelToTeam(player.serverLevel(), team, new ItemStack(Items.PAPER), sender) == null, "The mailbox refused a letter");
                }
                var filled = PlatformHelper.getMailboxContents(team);
                long letters = IntStream.range(0, filled.getContainerSize()).filter(i -> !filled.getItem(i).isEmpty()).count();
                require(letters == before.stream().filter(stack -> !stack.isEmpty()).count() + senders.size(), "The mailbox holds " + letters + " letters");
            } finally {
                mailbox = PlatformHelper.getMailboxContents(team);
                for (int i = 0; i < before.size(); i++) mailbox.setItem(i, before.get(i));
                if (borrowed) PlatformHelper.removeMailboxData(place);
            }
        });
    }

    private static List<Component> received(String key) {
        var all = ContactQuestsClientTestController.receivedSystemMessages;
        return all.subList(seen, all.size()).stream()
                .filter(message -> message.getContents() instanceof TranslatableContents contents && contents.getKey().equals(key)).toList();
    }

    /** 没有声音设备的机器上，原版不会播放任何声音，也就没有事件可数。 */
    private static boolean sound() throws Exception {
        var engine = net.minecraft.client.sounds.SoundManager.class.getDeclaredField("soundEngine");
        engine.setAccessible(true);
        var loaded = net.minecraft.client.sounds.SoundEngine.class.getDeclaredField("loaded");
        loaded.setAccessible(true);
        return loaded.getBoolean(engine.get(Minecraft.getInstance().getSoundManager()));
    }

    private static String send(String recipient, String task) throws Exception {
        var menu = menu();
        if (!recipient.equals(name()) || menu.names.isEmpty() || !recipient.equals(menu.names.getFirst())) return recipient + " ready, got " + state();
        var send = PostboxScreen.class.getDeclaredMethod("send");
        send.setAccessible(true);
        send.invoke(Minecraft.getInstance().screen);
        return null;
    }

    private static String sent(String task) {
        var data = ClientQuestFile.INSTANCE.selfTeamData;
        return menu().status == 2 && menu().parcel.getItem(0).isEmpty()
                && (data.isCompleted(task(task)) || ClientMailStatus.INSTANCE.remaining(task(task), data) == 0) ? null : "delivery of " + task + ", " + state();
    }

    private static PostboxScreenHandler menu() {
        var mc = Minecraft.getInstance();
        return mc.screen instanceof PostboxScreen screen && screen.getMenu() == mc.player.containerMenu ? screen.getMenu() : null;
    }

    private static String name() { return menu().playerName; }

    private static EditBox box() {
        return Minecraft.getInstance().screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
    }

    private static List<RecipientFiller.NameTag> tags() { return RecipientFiller.INSTANCE.nameTags(); }

    private static String state() {
        return "name=" + name() + ", options=" + RecipientFiller.INSTANCE.getOptions() + ", status=" + menu().status + ", names=" + menu().names
                + ", parcel=" + menu().parcel.getItem(0).getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
    }

    /** 用真实的鼠标事件点名字。 */
    private static void click(String name) {
        var screen = Minecraft.getInstance().screen;
        var tag = tags().stream().filter(it -> it.getName().equals(name)).findFirst().orElseThrow();
        var event = new ScreenEvent.MouseButtonPressed.Pre(screen, tag.getX() + tag.getWidth() / 2.0, tag.getY() + 5, 0);
        NeoForge.EVENT_BUS.post(event);
        require(event.isCanceled(), "The click was not handled");
    }

    private static int find(Item item, int count, int end) {
        var slots = Minecraft.getInstance().player.containerMenu.slots;
        for (int slot = 1; slot < end; slot++) {
            var content = slots.get(slot).getItem().getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
            if (content.is(item) && content.getCount() == count) return slot;
        }
        return -1;
    }

    /** 把邮筒里的包裹拿回背包，再放进装着指定物品的那一个。 */
    private static void place(Item item, int count) {
        var mc = Minecraft.getInstance();
        var menu = menu();
        if (!menu.parcel.getItem(0).isEmpty()) mc.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, mc.player);
        require(menu.parcel.getItem(0).isEmpty(), "The parcel could not be taken out of the postbox");
        int slot = find(item, count, menu.slots.size());
        require(slot > 0, "No parcel with " + count + " " + item);
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, mc.player);
        require(!menu.parcel.getItem(0).isEmpty(), "The parcel could not be put into the postbox");
    }

    private static ParcelTask task(String name) {
        return (ParcelTask) ClientQuestFile.INSTANCE.getTask(QuestKeys.INSTANCE.stableId(QuestKeys.Kind.TASK, ROOT + "/" + name + "/task"));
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

    private static Map<String, Object> quest(String name, String npc, String item, int count) {
        return Map.of("title", "Comfort " + name, "tasks", List.of(
                Map.of("type", "parcel", "npc", npc, "item", item, "count", count, "key", ROOT + "/" + name + "/task")));
    }

    private static void prepare(ServerPlayer player) {
        for (String npc : List.of(A, B, C)) NpcConfigManager.INSTANCE.getNpcData(npc).setDeliveryTime(0);
        QuestGraphBatch.Companion.run(player.serverLevel(), false, batch -> {
            batch.chapter(ROOT, Map.of("title", "Comfort"));
            batch.quest(ROOT, ROOT + "/a", quest("a", A, "minecraft:echo_shard", 64));
            batch.quest(ROOT, ROOT + "/b", quest("b", B, "minecraft:echo_shard", 4));
            batch.quest(ROOT, ROOT + "/c", quest("c", C, "minecraft:nautilus_shell", 2));
            return kotlin.Unit.INSTANCE;
        });
        var items = player.getInventory().items;
        inventory.clear();
        for (int i = 0; i < items.size(); i++) {
            inventory.add(items.get(i).copy());
            items.set(i, ItemStack.EMPTY);
        }
        int slot = 9;
        for (var content : List.of(new ItemStack(Items.ECHO_SHARD, 64), new ItemStack(Items.ECHO_SHARD, 4), new ItemStack(Items.ECHO_SHARD, 4),
                new ItemStack(Items.NAUTILUS_SHELL, 2), new ItemStack(Items.DIRT))) {
            items.set(slot++, ParcelItem.getParcel(new SimpleContainer(content), false, ""));
        }
        player.inventoryMenu.broadcastFullState();
    }

    private static void pass(String detail) { ContactQuestsClientTestController.assertCase("client.comfort." + current, true, detail); }

    private static void require(boolean condition, String problem) {
        if (!condition) throw new IllegalStateException("Step " + step + ": " + problem);
    }
}
