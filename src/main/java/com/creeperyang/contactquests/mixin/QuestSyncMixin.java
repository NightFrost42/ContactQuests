package com.creeperyang.contactquests.mixin;

import dev.ftb.mods.ftbquests.net.SyncQuestsMessage;
import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.task.TaskType;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 单机时客户端与内置服务端共用静态的类型 ID 表，完整读写任务文件必须互斥。
 * 用 synchronized 包住调用，读写中途抛出异常时锁也会释放。
 */
@Mixin(SyncQuestsMessage.class)
public abstract class QuestSyncMixin {
    @Redirect(method = "<init>(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/quest/BaseQuestFile;readNetDataFull(Lnet/minecraft/network/FriendlyByteBuf;)V"), remap = false)
    private void contactQuests$guardRead(BaseQuestFile file, FriendlyByteBuf buffer) {
        synchronized (TaskType.class) {
            file.readNetDataFull(buffer);
        }
    }

    @Redirect(method = "write", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/quest/BaseQuestFile;writeNetDataFull(Lnet/minecraft/network/FriendlyByteBuf;)V"), remap = false)
    private void contactQuests$guardWrite(BaseQuestFile file, FriendlyByteBuf buffer) {
        synchronized (TaskType.class) {
            file.writeNetDataFull(buffer);
        }
    }
}
