package com.creeperyang.contactquests.quest.reward

import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.config.RecipientConfig
import com.creeperyang.contactquests.config.TagConfig
import com.creeperyang.contactquests.data.CollectionSavedData
import com.creeperyang.contactquests.data.RewardDistributionManager
import dev.ftb.mods.ftblibrary.config.ConfigGroup
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.icon.ItemIcon
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.reward.Reward
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.neoforged.api.distmarker.Dist
import net.neoforged.api.distmarker.OnlyIn

abstract class ParcelRewardBase(id: Long, quest: Quest) : Reward(id, quest) {
    var targetAddressee: String = ContactConfig.defaultTargetAddressee.get()
    var isEnder: Boolean = false
    var hideContents: Boolean = false

    @OnlyIn(Dist.CLIENT)
    fun isContentsHiddenForViewer(): Boolean = hideContents &&
        (ClientQuestFile.INSTANCE == null || !ClientQuestFile.INSTANCE.canEdit())

    @OnlyIn(Dist.CLIENT)
    fun sealedIcon(): Icon = ItemIcon.getItemIcon("contact:parcel")

    var unlockTags: MutableList<String> = ArrayList()

    var enableTeamMultiplier: Boolean = false
    var teamRewardMultiplier: Float = 1.0f

    protected fun distributeItem(player: ServerPlayer, stack: ItemStack): Boolean {
        if (stack.isEmpty) return false

        if (unlockTags.isNotEmpty()) {
            val componentType = net.minecraft.core.component.DataComponents.CUSTOM_DATA

            val customData =
                stack.getOrDefault(componentType, net.minecraft.world.item.component.CustomData.EMPTY).copyTag()

            val tagList = ListTag()
            unlockTags.forEach { t -> tagList.add(StringTag.valueOf(t)) }
            customData.put("ContactQuestsUnlockTags", tagList)

            stack[componentType] = net.minecraft.world.item.component.CustomData.of(customData)
        }

        RewardDistributionManager.distribute(player, stack, targetAddressee, isEnder)
        returnStoredItems(player)
        return true
    }

    /** 奖励表委托执行非物品型原生奖励时同样会调用本方法触发寄存物品随奖返还。 */
    protected fun returnStoredItems(player: ServerPlayer) {
        // 奖励已被发奖缓冲区接收后才触发返还；若 NPC 退回异常绝不能把奖励重新退回可重复领取状态。
        try {
            CollectionSavedData.get(player.server.overworld()).returnReward(player, targetAddressee, isEnder)
        } catch (exception: Exception) {
            ContactQuests.error("Failed to return stored items for %s: %s", targetAddressee, exception)
        } catch (changed: LinkageError) {
            ContactCompat.disable(ContactCompat.Feature.REPLIES, changed)
        }
    }

    fun calculateMultipliedCount(originalCount: Int, player: ServerPlayer): Int {
        if (!enableTeamMultiplier) return originalCount

        val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null) ?: return originalCount

        // 用双精度计算后再收窄：Int 相乘会溢出成负数，倍率小于 1 时也至少发出 1 个。
        val scaled = originalCount.toDouble() * team.members.size * teamRewardMultiplier
        return scaled.toLong().coerceIn(1L, maxOf(originalCount, MAX_MULTIPLIED_COUNT).toLong()).toInt()
    }

    companion object {
        private const val MAX_MULTIPLIED_COUNT = 1_000_000
    }

    override fun writeData(nbt: CompoundTag, provider: HolderLookup.Provider) {
        super.writeData(nbt, provider)
        nbt.putString("target_addressee", targetAddressee)
        nbt.putBoolean("is_ender", isEnder)
        nbt.putBoolean("hide_contents", hideContents)

        nbt.putBoolean("is_team_reward", enableTeamMultiplier)
        nbt.putFloat("team_reward_multiplier", teamRewardMultiplier)

        if (unlockTags.isNotEmpty()) {
            val list = ListTag()
            unlockTags.forEach { list.add(StringTag.valueOf(it)) }
            nbt.put("unlock_tags", list)
        }
    }

    override fun readData(nbt: CompoundTag, provider: HolderLookup.Provider) {
        super.readData(nbt, provider)
        if (nbt.contains("target_addressee")) targetAddressee = nbt.getString("target_addressee")
        isEnder = nbt.getBoolean("is_ender")
        hideContents = nbt.getBoolean("hide_contents")

        enableTeamMultiplier = nbt.getBoolean("is_team_reward")
        teamRewardMultiplier = if (nbt.contains("team_reward_multiplier")) {
            nbt.getFloat("team_reward_multiplier")
        } else {
            1.0f
        }

        unlockTags.clear()
        if (nbt.contains("unlock_tags")) {
            val list = nbt.getList("unlock_tags", 8)
            list.forEach { unlockTags.add(it.asString) }
        }
    }

    override fun writeNetData(buffer: RegistryFriendlyByteBuf) {
        super.writeNetData(buffer)
        buffer.writeUtf(targetAddressee)
        buffer.writeBoolean(isEnder)
        buffer.writeBoolean(hideContents)

        buffer.writeBoolean(enableTeamMultiplier)
        buffer.writeFloat(teamRewardMultiplier)

        buffer.writeVarInt(unlockTags.size)
        unlockTags.forEach { buffer.writeUtf(it) }
    }

    override fun readNetData(buffer: RegistryFriendlyByteBuf) {
        super.readNetData(buffer)
        targetAddressee = buffer.readUtf()
        isEnder = buffer.readBoolean()
        hideContents = buffer.readBoolean()

        enableTeamMultiplier = buffer.readBoolean()
        teamRewardMultiplier = buffer.readFloat()

        val size = buffer.readVarInt()
        unlockTags.clear()
        repeat(size) { unlockTags.add(buffer.readUtf()) }
    }

    @OnlyIn(Dist.CLIENT)
    override fun fillConfigGroup(config: ConfigGroup) {
        super.fillConfigGroup(config)
        // 先是寄什么，再是怎么寄，最后是附带的效果。
        config.addBool("hide_contents", hideContents, { hideContents = it }, false)
            .setNameKey("contactquests.reward.hide_contents")
            .setOrder(11)
        config.add("target_addressee", RecipientConfig(), targetAddressee, { v -> targetAddressee = v }, ContactConfig.defaultTargetAddressee.get())
            .setNameKey("contact.quest.sender_name")
            .setOrder(1)

        config.addBool("is_ender", isEnder, { v -> isEnder = v }, false)
            .setNameKey("contact.quest.is_ender")
            .setOrder(10)

        config.addBool("is_team_reward", enableTeamMultiplier, { v -> enableTeamMultiplier = v }, false)
            .setNameKey("contactquest.reward.is_team_reward")
            .setOrder(13)

        config.addDouble(
            "team_reward_multiplier",
            teamRewardMultiplier.toDouble(),
            { v -> teamRewardMultiplier = v.toFloat() },
            1.0,
            0.0,
            100.0
        )
            .setNameKey("contactquest.reward.team_reward_multiplier")
            .setOrder(14)

        val tagConfig = TagConfig(questFile, unlockTags)

        config.addList("unlock_tags", unlockTags, tagConfig, { v ->
            unlockTags.clear()
            unlockTags.addAll(v)
        }, "")
            .setNameKey("contactquests.config.unlock_tags")
            .setOrder(12)
    }
}
