package com.creeperyang.contactquests.compat.ftb

import com.creeperyang.contactquests.compat.FeatureGuard
import net.neoforged.api.distmarker.Dist
import net.neoforged.fml.loading.FMLEnvironment

/**
 * FTB Quests 小版本更新时，界面、文字和规则的改动只停用对应功能。
 * 任务与队伍数据的读写仍是必需的：它们对不上时继续运行会丢数据，所以必须先更新 ContactQuests。
 */
object FtbCompat {
    /** [mixins] 是该功能必须接入的注入；[client] 为 true 的只在客户端检查。 */
    enum class Feature(val client: Boolean, vararg val mixins: String) {
        EDITOR(true, "GuiProvidersMixin", "QuestEditorMixin"),
        QUEST_BOOK(true, "OtherButtonsPanelTopMixin", "TaskButtonMixin", "QuestDeadlineMixin"),
        SEALED(true, "MailRewardPresentationMixin", "RewardButtonMixin"),
        RULES(false, "QuestRulesMixin", "TeamDataRulesMixin"),
        QUEST_TEXT(false, "QuestTextMixin"),
        QUEST_EVENTS(false, "QuestProgressMutationMixin", "TeamDataEventsMixin"),
        SCRIPT_QUESTS(false, "QuestFileAccessor"),
        SAVED_EDITS(false, "SavedOverrideMixin"),
        TEAM_TAGS(false, "TeamDataMergeMixin"),
        INLINE_TABLES(false, "InlineQuestTextMixin", "InlineTableMetadataMixin", "InlineTranslationMixin", "NativeInlineRewardMixin"),
        QUEST_NUMBERS(false, "QuestNumbersMixin"),
        LOCAL_SYNC(false, "QuestSyncMixin")
    }

    private const val ROOT = "dev.ftb.mods.ftbquests."
    private val targets = listOf("quest.QuestObjectBase", "quest.Quest", "quest.TeamData", "quest.BaseQuestFile", "quest.ServerQuestFile",
        "quest.loot.RewardTable", "quest.reward.RandomReward", "quest.reward.ItemReward", "quest.translation.TranslationManager")
    private val clientTargets = listOf("client.GuiProviders", "client.gui.quests.TaskButton", "client.gui.quests.RewardButton",
        "client.gui.quests.OtherButtonsPanelTop")

    val guard = FeatureGuard<Feature>("ftbquests", "FTB Quests")

    fun check() {
        val client = FMLEnvironment.dist == Dist.CLIENT
        guard.check((if (client) targets + clientTargets else targets).map { ROOT + it },
            Feature.entries.filter { client || !it.client }.associateWith { it.mixins.toList() })
    }

    @JvmStatic
    fun isAvailable(feature: Feature): Boolean = guard.isAvailable(feature)

    /** 执行会用到 FTB 界面代码的步骤。对应的类或方法已经改变时停用该功能，不让界面崩溃。 */
    @JvmStatic
    fun run(feature: Feature, action: Runnable) {
        if (!isAvailable(feature)) return
        try {
            action.run()
        } catch (error: LinkageError) {
            guard.disable(feature, error)
        }
    }
}
