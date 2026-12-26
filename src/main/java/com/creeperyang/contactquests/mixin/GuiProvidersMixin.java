package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.quest.reward.*;
import com.creeperyang.contactquests.quest.task.ParcelTask;
import com.creeperyang.contactquests.quest.task.RedPacketTask;
import com.creeperyang.contactquests.quest.task.TaskRegistry;
import dev.ftb.mods.ftblibrary.config.ConfigCallback;
import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftblibrary.config.ItemStackConfig;
import dev.ftb.mods.ftblibrary.config.ui.EditConfigScreen;
import dev.ftb.mods.ftblibrary.config.ui.resource.SelectItemStackScreen;
import dev.ftb.mods.ftbquests.client.GuiProviders;
import dev.ftb.mods.ftbquests.client.gui.SelectQuestObjectScreen;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.QuestObjectType;
import dev.ftb.mods.ftbquests.quest.loot.RewardTable;
import dev.ftb.mods.ftbquests.util.ConfigQuestObject;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 为 ContactQuests 的邮寄任务与包裹奖励注入 FTB Quests 客户端编辑器提供器。 */
@Mixin(GuiProviders.class)
public abstract class GuiProvidersMixin {
    /** 收件人每次都要填，所以选好物品后接着打开设置，点了确认才建出来。 */
    @Unique
    private static void contactquests$openSettings(QuestObjectBase object, ConfigCallback done) {
        ConfigGroup group = new ConfigGroup("ftbquests", done);
        object.fillConfigGroup(object.createSubGroup(group));
        new EditConfigScreen(group).openGui();
    }

    @Inject(method = "setTaskGuiProviders", at = @At("TAIL"), remap = false)
    private static void setMyTaskGuiProviders(CallbackInfo ci) {
        TaskRegistry.PARCEL.setGuiProvider((gui, quest, callback) -> {
            ItemStackConfig c = new ItemStackConfig(false, false);

            new SelectItemStackScreen(c, accepted -> {
                if (!accepted) {
                    gui.run();
                    return;
                }
                ParcelTask parcelTask = new ParcelTask(0L, quest).setStackAndCount(c.getValue(), c.getValue().getCount());
                contactquests$openSettings(parcelTask, confirmed -> {
                    gui.run();
                    if (confirmed) callback.accept(parcelTask);
                });
            }).openGui();
        });
        TaskRegistry.RED_PACKET.setGuiProvider((gui, quest, callback) -> {
            ItemStackConfig c = new ItemStackConfig(false, false);

            new SelectItemStackScreen(c, accepted -> {
                if (!accepted) {
                    gui.run();
                    return;
                }
                RedPacketTask redPacketTask = new RedPacketTask(0L, quest).setStackAndCount(c.getValue(), c.getValue().getCount());
                contactquests$openSettings(redPacketTask, confirmed -> {
                    gui.run();
                    if (confirmed) callback.accept(redPacketTask);
                });
            }).openGui();
        });
    }

    @Inject(method = "setRewardGuiProviders", at = @At("TAIL"), remap = false)
    private static void setMyRewardGuiProviders(CallbackInfo ci) {
        RewardRegistry.INSTANCE.getPARCEL().setGuiProvider((gui, quest, callback) -> {
            ItemStackConfig c = new ItemStackConfig(false, false);
            new SelectItemStackScreen(c, accepted -> {
                if (!accepted) {
                    gui.run();
                    return;
                }
                ItemStack copy = c.getValue().copy();
                copy.setCount(1);
                ParcelReward reward = new ParcelReward(0L, quest);
                reward.setItem(copy);
                reward.setCount(c.getValue().getCount());
                contactquests$openSettings(reward, confirmed -> {
                    if (confirmed) callback.accept(reward);
                    gui.run();
                });
            }).openGui();
        });

        RewardRegistry.INSTANCE.getPARCEL_RANDOM().setGuiProvider((gui, quest, callback) -> {
            ConfigQuestObject<RewardTable> config = new ConfigQuestObject<>(QuestObjectType.REWARD_TABLE);

            SelectQuestObjectScreen<?> s = new SelectQuestObjectScreen<>(config, accepted -> {
                if (!accepted) {
                    gui.run();
                    return;
                }
                ParcelRandomReward reward = new ParcelRandomReward(0L, quest);
                reward.setTable(config.getValue());
                contactquests$openSettings(reward, confirmed -> {
                    if (confirmed) callback.accept(reward);
                    gui.run();
                });
            });
            s.setTitle(Component.translatable("ftbquests.gui.select_reward_table"));
            s.setHasSearchBox(true);
            s.openGui();
        });

        RewardRegistry.INSTANCE.getPARCEL_ALL_TABLE().setGuiProvider((gui, quest, callback) -> {
            ConfigQuestObject<RewardTable> config = new ConfigQuestObject<>(QuestObjectType.REWARD_TABLE);

            SelectQuestObjectScreen<?> s = new SelectQuestObjectScreen<>(config, accepted -> {
                if (!accepted) {
                    gui.run();
                    return;
                }
                ParcelAllTableReward reward = new ParcelAllTableReward(0L, quest);
                reward.setTable(config.getValue());
                contactquests$openSettings(reward, confirmed -> {
                    if (confirmed) callback.accept(reward);
                    gui.run();
                });
            });
            s.setTitle(Component.translatable("ftbquests.gui.select_reward_table"));
            s.setHasSearchBox(true);
            s.openGui();
        });

        RewardRegistry.INSTANCE.getRED_PACKET().setGuiProvider((gui, quest, callback) -> {
            ItemStackConfig c = new ItemStackConfig(false, false);
            new SelectItemStackScreen(c, accepted -> {
                if (!accepted) {
                    gui.run();
                    return;
                }
                ItemStack copy = c.getValue().copy();
                copy.setCount(1);
                RedPacketReward reward = new RedPacketReward(0L, quest);
                reward.setItem(copy);
                reward.setCount(c.getValue().getCount());
                contactquests$openSettings(reward, confirmed -> {
                    if (confirmed) callback.accept(reward);
                    gui.run();
                });
            }).openGui();
        });
    }
}
