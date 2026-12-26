package com.creeperyang.contactquests.command

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.data.MailKind
import com.creeperyang.contactquests.data.MailOverview
import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.llm.NpcLlmService
import com.creeperyang.contactquests.llm.NpcLlmUsage
import com.creeperyang.contactquests.quest.QuestAudit
import com.creeperyang.contactquests.quest.QuestTexts
import com.creeperyang.contactquests.quest.TagNames
import com.creeperyang.contactquests.utils.PlayerNames
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import java.util.UUID

/** `/contactquests admin validate` 与 `status`：只查看，不改动任何东西。 */
internal object AdminCommands {
    private const val MAX_FINDINGS = 15
    private const val MAX_HOLDUPS = 10

    fun validate(): LiteralArgumentBuilder<CommandSourceStack> = Commands.literal("validate").executes { validate(it.source) }

    fun status(): LiteralArgumentBuilder<CommandSourceStack> = Commands.literal("status")
        .executes { status(it.source, null) }
        .then(Commands.argument("player", StringArgumentType.string())
            .suggests { context, builder ->
                SharedSuggestionProvider.suggest(PlayerNames.all(context.source.server).map(StringArgumentType::escapeIfRequired), builder)
            }
            .executes {
                val name = StringArgumentType.getString(it, "player")
                val id = PlayerNames.find(it.source.server, name)
                if (id != null) status(it.source, id) else {
                    it.source.sendFailure(Component.translatable("contactquests.command.status.no_player", name))
                    0
                }
            })

    private fun validate(source: CommandSourceStack): Int {
        val file = ServerQuestFile.INSTANCE ?: return 0
        val findings = QuestAudit.run(file)
        val quests = file.allChapters.sumOf { it.quests.size }
        if (findings.isEmpty()) {
            source.say(Component.translatable("contactquests.command.validate.clean", quests).withStyle(ChatFormatting.GREEN))
            return 1
        }
        fun count(level: QuestAudit.Level) = findings.count { it.level == level }
        source.say(Component.translatable("contactquests.command.validate.summary", quests,
            count(QuestAudit.Level.ERROR), count(QuestAudit.Level.WARNING), count(QuestAudit.Level.NOTE)))
        findings.take(MAX_FINDINGS).forEach { source.say(line(it, source)) }
        if (findings.size > MAX_FINDINGS) {
            source.say(Component.translatable("contactquests.command.import.more", findings.size - MAX_FINDINGS).withStyle(ChatFormatting.GRAY))
            ContactQuests.LOGGER.info("ContactQuests validate:\n{}", findings.joinToString("\n") { finding ->
                "[${finding.level}] " + finding.quest?.let { "${it.codeString} " }.orEmpty() + line(finding).string
            })
        }
        return if (count(QuestAudit.Level.ERROR) == 0) 1 else 0
    }

    private fun line(finding: QuestAudit.Finding, source: CommandSourceStack? = null): MutableComponent = Component.empty()
        .append(Component.literal("■ ").withStyle(finding.level.color))
        .apply { finding.quest?.let { append(link(it, source)).append(" ") } }
        .append(finding.message)

    /** 点击后在任务书里打开。 */
    fun link(quest: Quest, source: CommandSourceStack?): Component = Component.translatable("contactquests.message.click_to_open", QuestTexts.name(quest, source?.player)).withStyle {
        it.withColor(ChatFormatting.AQUA)
            .withClickEvent(ClickEvent(ClickEvent.Action.RUN_COMMAND, "/contactquests open ${quest.codeString}"))
            .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("contactquests.quest.id", quest.codeString)))
    }

    private fun status(source: CommandSourceStack, player: UUID?): Int {
        val overview = MailOverview(source.server, player)
        source.say(if (player == null) Component.translatable("contactquests.command.status.title")
            else Component.translatable("contactquests.command.status.title_player", PlayerNames.of(source.server, player)))

        if (overview.counts.isEmpty()) source.say(row("no_mail"))
        overview.counts.forEach { (kind, reasons) ->
            source.say(row("mail", kind(kind), reasons.values.sum(), TagNames.join(reasons.map { (reason, count) -> reason(reason).append(" $count") })))
        }
        if (overview.stored.isNotEmpty()) {
            source.say(row("stored", overview.stored.values.sum(), overview.stored.entries.joinToString { (npc, items) -> "$npc $items" }))
        }
        val waiting = overview.conversations.sumOf { it.queuedCount }
        val failing = overview.conversations.filter { it.failures > 0 }
        if (NpcLlmConfig.current().enabled || waiting > 0) {
            source.say(row("ai", overview.conversations.size, waiting, overview.conversations.count { it.pendingId != null }))
            if (failing.isNotEmpty()) source.say(row("ai_failing", failing.joinToString { "${it.npc} ×${it.failures}" }).withStyle(ChatFormatting.YELLOW))
            if (player != null) source.say(row("ai_letters", overview.ai.usage.letters(player) { true })) else aiUsage(source, overview.ai.usage)
            val exhausted = NpcLlmService.exhausted(overview.ai)
            if (exhausted.isNotEmpty()) source.say(row("ai_exhausted", exhausted.joinToString()).withStyle(ChatFormatting.YELLOW))
        }
        mailboxes(source, overview, player)

        if (overview.holdups.isEmpty()) return 1
        source.say(Component.translatable("contactquests.command.status.stuck").withStyle(ChatFormatting.YELLOW))
        overview.holdups.entries.sortedByDescending { it.value }.take(MAX_HOLDUPS).forEach { (holdup, count) ->
            source.say(Component.literal("- ").append(Component.translatable("contactquests.command.status.holdup",
                PlayerNames.of(source.server, holdup.player), kind(holdup.kind), count, reason(holdup.reason),
                Component.translatable("contactquests.status.advice." + holdup.reason.name.lowercase()).withStyle(ChatFormatting.GRAY))))
        }
        if (overview.holdups.size > MAX_HOLDUPS) source.say(row("more", overview.holdups.size - MAX_HOLDUPS))
        return 1
    }

    private fun aiUsage(source: CommandSourceStack, usage: NpcLlmUsage) {
        val total = usage.total()
        val limit = NpcLlmConfig.current().dailyLimit.maxRequests
        source.say(if (limit == 0) row("ai_today_unlimited", total.requests) else row("ai_today", total.requests, (limit - total.requests).coerceAtLeast(0)))
        if (total.input + total.output > 0) {
            source.say(row("ai_tokens", total.input, total.output).apply {
                if (total.unreported > 0) append(Component.translatable("contactquests.command.status.ai_tokens_partial", total.unreported))
            })
        } else if (total.unreported > 0) source.say(row("ai_tokens_missing"))
    }

    private fun mailboxes(source: CommandSourceStack, overview: MailOverview, player: UUID?) {
        val boxes = overview.mailboxes
        if (player != null && boxes.isEmpty()) return source.say(row("no_mailbox"))
        source.say(row("mailboxes", boxes.size))
        val wrong = boxes.filterValues { it == MailOverview.Mailbox.MISMATCH }.keys
        if (wrong.isNotEmpty()) {
            source.say(row("mailbox_mismatch", TagNames.join(wrong.map { it.name })).withStyle(ChatFormatting.YELLOW))
        }
        val unloaded = boxes.values.count { it == MailOverview.Mailbox.UNLOADED }
        if (unloaded > 0) source.say(row("mailbox_unloaded", unloaded).withStyle(ChatFormatting.GRAY))
    }

    private fun row(key: String, vararg args: Any): MutableComponent =
        Component.literal("- ").append(Component.translatable("contactquests.command.status.$key", *args))

    private fun kind(kind: MailKind) = Component.translatable("contactquests.status.kind." + kind.name.lowercase())
    private fun reason(reason: MailOverview.Reason) = Component.translatable("contactquests.status.reason." + reason.name.lowercase())
    private fun CommandSourceStack.say(message: Component) = sendSuccess({ message }, false)
}
