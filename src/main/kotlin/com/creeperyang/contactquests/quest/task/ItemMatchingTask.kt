package com.creeperyang.contactquests.quest.task

import dev.ftb.mods.ftbquests.util.NBTUtils
import dev.ftb.mods.ftblibrary.config.ConfigGroup
import dev.ftb.mods.ftblibrary.config.Tristate
import dev.ftb.mods.ftbquests.api.FTBQuestsTags
import dev.ftb.mods.ftbquests.integration.item_filtering.ItemMatchingSystem
import dev.ftb.mods.ftbquests.quest.Quest
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.ItemStack
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.api.distmarker.OnlyIn

abstract class ItemMatchingTask(id: Long, quest: Quest) : ContactTask(id, quest) {

    var itemStack: ItemStack = ItemStack.EMPTY
    var matchNBT: Tristate = Tristate.DEFAULT
    var weakNBTmatch: Boolean = false

    private val checkNNTItemFilters = TagKey.create(Registries.ITEM, ResourceLocation("itemfilters", "check_nbt"))

    override fun writeData(nbt: CompoundTag) {
        super.writeData(nbt)
        val toSave = itemStack.copy()
        toSave.count = 1
        NBTUtils.write(nbt, getItemNbtKey(), toSave)

        matchNBT.write(nbt, "match_nbt")
        if (weakNBTmatch) {
            nbt.putBoolean("weak_nbt_match", true)
        }
    }

    override fun readData(nbt: CompoundTag) {
        super.readData(nbt)
        itemStack = NBTUtils.read(nbt, getItemNbtKey())

        matchNBT = Tristate.read(nbt, "match_nbt")
        weakNBTmatch = nbt.getBoolean("weak_nbt_match")
    }

    override fun writeNetData(buffer: FriendlyByteBuf) {
        super.writeNetData(buffer)
        buffer.writeItem(itemStack)
        matchNBT.write(buffer)
        buffer.writeBoolean(weakNBTmatch)
    }

    override fun readNetData(buffer: FriendlyByteBuf) {
        super.readNetData(buffer)
        itemStack = buffer.readItem()
        matchNBT = Tristate.read(buffer)
        weakNBTmatch = buffer.readBoolean()
    }

    @OnlyIn(Dist.CLIENT)
    override fun fillConfigGroup(config: ConfigGroup) {
        super.fillConfigGroup(config)
        config.addItemStack("item", itemStack, { v: ItemStack -> itemStack = v }, ItemStack.EMPTY, true, false)
            .setNameKey(getConfigNameKey()).setOrder(2)
        config.addTristate("match_nbt", matchNBT, { v: Tristate -> matchNBT = v }, Tristate.DEFAULT).setOrder(4)
        config.addBool("weak_nbt_match", weakNBTmatch, { v: Boolean -> weakNBTmatch = v }, false).setOrder(5)
    }

    override fun getValidDisplayItems(): MutableList<ItemStack> {
        return ItemMatchingSystem.INSTANCE.getAllMatchingStacks(itemStack)
    }

    override fun itemName(): Component =
        if (itemStack.isEmpty) Component.translatable("contactquests.task.any_item") else itemStack.hoverName

    fun isTargetItem(stack: ItemStack): Boolean {
        if (itemStack.isEmpty) return false
        return ItemMatchingSystem.INSTANCE.doesItemMatch(itemStack, stack, shouldMatchNBT(), weakNBTmatch)
    }

    fun shouldMatchNBT(): Boolean {
        return when (matchNBT) {
            Tristate.TRUE -> true
            Tristate.FALSE -> false
            Tristate.DEFAULT -> hasNBTCheckTag()
        }
    }

    private fun hasNBTCheckTag(): Boolean {
        return itemStack.`is`(FTBQuestsTags.Items.CHECK_NBT)
                || itemStack.`is`(checkNNTItemFilters)
    }

    open fun getItemNbtKey() = "item"
    open fun getConfigNameKey() = "contactquest.task.parcel.item"
}