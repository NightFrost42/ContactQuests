package com.creeperyang.contactquests.quest.reward

import dev.ftb.mods.ftbquests.quest.reward.ItemReward
import net.minecraft.nbt.CompoundTag

/** FTB 物品奖励的随机数量与限领一次没有公开的读取方法。这里读它写进任务文件的字段，比私有字段名更稳定。 */
class ItemRewardSettings(reward: ItemReward) {
    private val data = CompoundTag().also { reward.writeData(it, reward.questFile.holderLookup()) }

    val randomBonus: Int get() = data.getInt("random_bonus").coerceAtLeast(0)
    val onlyOne: Boolean get() = data.getBoolean("only_one")
}
