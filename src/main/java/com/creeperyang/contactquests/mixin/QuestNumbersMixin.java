package com.creeperyang.contactquests.mixin;

import dev.ftb.mods.ftbquests.quest.Quest;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 补全 FTB 保存和同步时丢掉的整数设置。优先级靠后，保证网络数据排在 {@link QuestMixin} 之后。 */
@Mixin(value = Quest.class, priority = 1100)
public abstract class QuestNumbersMixin {
    @Shadow(remap = false) private int minRequiredDependencies;
    @Shadow(remap = false) private int repeatCooldown;

    /** FTB 写任务文件时会把这个整数强转为 byte，这里补写完整的值。 */
    @Inject(method = "writeData", at = @At("TAIL"), remap = false)
    private void writeFullDependencyCount(CompoundTag nbt, HolderLookup.Provider provider, CallbackInfo ci) {
        if (minRequiredDependencies > 0) nbt.putInt("min_required_dependencies", minRequiredDependencies);
    }

    /** 即使任务当前不可重复，也保留作者填写的冷却时间。 */
    @Inject(method = "writeNetData", at = @At("TAIL"), remap = false)
    private void writeCooldownNet(RegistryFriendlyByteBuf buffer, CallbackInfo ci) { buffer.writeInt(repeatCooldown); }

    @Inject(method = "readNetData", at = @At("TAIL"), remap = false)
    private void readCooldownNet(RegistryFriendlyByteBuf buffer, CallbackInfo ci) { repeatCooldown = buffer.readInt(); }
}
