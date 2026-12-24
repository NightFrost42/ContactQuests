package com.creeperyang.contactquests.llm

import com.creeperyang.contactquests.mixin.ItemRewardAccessor
import com.creeperyang.contactquests.quest.reward.ParcelAllTableReward
import com.creeperyang.contactquests.quest.reward.ParcelRandomReward
import com.creeperyang.contactquests.quest.reward.ParcelReward
import com.creeperyang.contactquests.quest.reward.RedPacketReward
import dev.ftb.mods.ftbquests.quest.reward.ItemReward
import dev.ftb.mods.ftbquests.quest.reward.Reward
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.ItemStack

/** 检查 AI 准备发布的奖励。直接检查解析后的奖励对象，因此不受工具参数写法影响。 */
internal object NpcLlmRewardLimits {
    /** 一份奖励最多可能给出的份数与物品总数。 */
    private data class Size(val rewards: Int, val items: Long)

    fun check(rewards: List<Reward>, limits: NpcLlmConfig.RewardLimits) {
        val sizes = rewards.map { measure(it, limits) }
        val count = sizes.sumOf { it.rewards }
        require(count <= limits.maxRewards) { "A quest may give at most ${limits.maxRewards} rewards, not $count" }
        val total = sizes.sumOf { it.items }
        require(total <= limits.maxTotalItems) { "A quest may give at most ${limits.maxTotalItems} items in total, not $total" }
    }

    private fun measure(reward: Reward, limits: NpcLlmConfig.RewardLimits): Size = when (reward) {
        is ParcelReward -> item(reward.item, reward.count, reward.randomBonus, limits)
        is RedPacketReward -> item(reward.item, reward.count, reward.randomBonus, limits)
        is ItemReward -> item(reward.item, reward.count, (reward as ItemRewardAccessor).`contactQuests$getRandomBonus`(), limits)
        is ParcelRandomReward -> {
            val entries = reward.table?.weightedRewards.orEmpty().map { measure(it.reward, limits) }
            // “全部发放”会给出表内每一项；随机与自选只给其中一项，按最多的一项计算。
            if (reward is ParcelAllTableReward) Size(entries.sumOf { it.rewards }, entries.sumOf { it.items })
            else Size(1, entries.maxOfOrNull { it.items } ?: 0)
        }
        else -> Size(1, 0)
    }

    private fun item(stack: ItemStack, count: Int, randomBonus: Int, limits: NpcLlmConfig.RewardLimits): Size {
        val id = BuiltInRegistries.ITEM.getKey(stack.item)
        val amount = count.toLong() + randomBonus.coerceAtLeast(0)
        require(amount <= limits.maxItemCount) { "At most ${limits.maxItemCount} of $id per reward, not $amount" }
        // 有耐久的物品自带 Damage:0，与全新物品相同的 NBT 不算自定义数据。
        val plain = stack.tag.let { it == null || it.isEmpty || it == ItemStack(stack.item).tag }
        require(limits.allowItemData || plain) { "Rewards may not carry custom item data: $id" }
        require(limits.allowedItems.isEmpty() || limits.allowedItems.any { matches(stack, id, it) }) { "$id is not an allowed reward" }
        require(limits.deniedItems.none { matches(stack, id, it) }) { "$id is not allowed as a reward" }
        return Size(1, amount)
    }

    private fun matches(stack: ItemStack, id: ResourceLocation, rule: String): Boolean {
        val target = ResourceLocation.tryParse(rule.removePrefix("#")) ?: return false
        return if (rule.startsWith("#")) stack.`is`(TagKey.create(Registries.ITEM, target)) else id == target
    }
}
