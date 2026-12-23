package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.ContactQuests
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag

/** 逐条读取存档记录。单条损坏只跳过该条；若让异常抛出，整份存档会被当成空数据覆盖。 */
internal inline fun ListTag.forEachRecord(name: String, read: (CompoundTag) -> Unit) {
    for (i in 0 until size) {
        try {
            read(getCompound(i))
        } catch (failure: Exception) {
            ContactQuests.error("Skipping damaged record %s in %s", i, name, failure)
        }
    }
}
