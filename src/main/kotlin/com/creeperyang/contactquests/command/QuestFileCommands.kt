package com.creeperyang.contactquests.command

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.config.StarterFiles
import com.creeperyang.contactquests.quest.QuestFiles
import com.creeperyang.contactquests.quest.QuestGraphSettings
import com.creeperyang.contactquests.quest.QuestKeys
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.SuggestionProvider
import dev.ftb.mods.ftbquests.quest.Chapter
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import java.nio.file.NoSuchFileException
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel

/** `/contactquests admin export`、`import` 与 `setup`：不写脚本也能搬运和批量修改任务。 */
internal object QuestFileCommands {
    private const val ALL = "all"
    private const val MAX_SHOWN = 8

    private val chapterNames = SuggestionProvider<CommandSourceStack> { context, builder ->
        val chapters = ServerQuestFile.INSTANCE?.allChapters.orEmpty()
        SharedSuggestionProvider.suggest((listOf(ALL) + chapters.map { name(it, context.source.level) }).map(StringArgumentType::escapeIfRequired), builder)
    }
    private val fileNames = SuggestionProvider<CommandSourceStack> { _, builder ->
        SharedSuggestionProvider.suggest(QuestFiles.names().map(StringArgumentType::escapeIfRequired), builder)
    }

    fun export(): LiteralArgumentBuilder<CommandSourceStack> = Commands.literal("export").then(
        Commands.argument("chapter", StringArgumentType.string()).suggests(chapterNames)
            .executes { export(it, null) }
            .then(Commands.argument("file", StringArgumentType.string()).suggests(fileNames)
                .executes { export(it, StringArgumentType.getString(it, "file")) })
    )

    fun import(): LiteralArgumentBuilder<CommandSourceStack> = Commands.literal("import").then(
        Commands.argument("file", StringArgumentType.string()).suggests(fileNames)
            .executes { import(it, false) }
            .then(Commands.literal("check").executes { import(it, true) })
    )

    fun setup(): LiteralArgumentBuilder<CommandSourceStack> = Commands.literal("setup").executes(::setup)

    /** 脚本建的章节用键名，编辑器建的用文件名，都比 16 位 ID 好认。 */
    private fun name(chapter: Chapter, level: ServerLevel): String =
        QuestKeys.name(chapter).takeIf { it != chapter.codeString } ?: QuestGraphSettings.filename(chapter, level)

    private fun export(context: CommandContext<CommandSourceStack>, fileName: String?): Int {
        val source = context.source
        val wanted = StringArgumentType.getString(context, "chapter")
        val target = fileName ?: wanted.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return run(source, target) {
            val file = ServerQuestFile.INSTANCE
            val chapters = if (wanted == ALL) file.allChapters.toList()
                else listOfNotNull(QuestKeys.find(file, wanted, QuestKeys.Kind.CHAPTER) as? Chapter
                    ?: file.allChapters.firstOrNull { QuestGraphSettings.filename(it, source.level) == wanted })
            if (chapters.isEmpty()) {
                source.sendFailure(Component.translatable("contactquests.command.export.no_chapter", wanted))
                return@run 0
            }
            val (path, result) = QuestFiles.save(source.server.overworld(), chapters, target)
            source.sendSuccess({ Component.translatable("contactquests.command.export.success", result.quests, path.fileName.toString()) }, true)
            fun note(key: String, vararg values: Any) =
                source.sendSuccess({ Component.translatable("contactquests.command.export.$key", *values).withStyle(ChatFormatting.YELLOW) }, false)
            if (result.outside.isNotEmpty()) note("outside", result.outside.joinToString())
            if (result.tables.isNotEmpty()) note("tables", result.tables.joinToString())
            if (result.images + result.links > 0) note("pictures", result.images, result.links)
            if (result.skipped.isNotEmpty()) note("skipped", result.skipped.joinToString())
            result.quests
        }
    }

    private fun import(context: CommandContext<CommandSourceStack>, checkOnly: Boolean): Int {
        val source = context.source
        val fileName = StringArgumentType.getString(context, "file")
        return run(source, fileName) {
            val result = QuestFiles.load(source.server.overworld(), fileName, checkOnly)
            if (result.ok) {
                val key = if (checkOnly) "contactquests.command.import.check" else "contactquests.command.import.success"
                source.sendSuccess({ Component.translatable(key, result.created, result.updated, result.removed) }, !checkOnly)
                1
            } else {
                source.sendFailure(Component.translatable("contactquests.command.import.problems", result.errors.size))
                result.errors.take(MAX_SHOWN).forEach { source.sendFailure(Component.literal("- $it")) }
                if (result.errors.size > MAX_SHOWN) source.sendFailure(Component.translatable("contactquests.command.import.more", result.errors.size - MAX_SHOWN))
                ContactQuests.LOGGER.warn("{}: {}", fileName, result)
                0
            }
        }
    }

    private fun setup(context: CommandContext<CommandSourceStack>): Int = run(context.source, "contactquests") {
        val result = StarterFiles.write()
        context.source.sendSuccess({ Component.translatable("contactquests.command.setup.success", result.written.size) }, true)
        result.written.forEach { context.source.sendSuccess({ Component.literal("- $it").withStyle(ChatFormatting.GRAY) }, false) }
        if (result.written.any { it.startsWith(StarterFiles.SCRIPTS) }) context.source.sendSuccess({
            Component.translatable("contactquests.command.setup.scripts", StarterFiles.SCRIPTS, "kubejs/server_scripts")
        }, false)
        if (result.kept.isNotEmpty()) context.source.sendSuccess({
            Component.translatable("contactquests.command.setup.kept", result.kept.joinToString()).withStyle(ChatFormatting.YELLOW)
        }, false)
        1
    }

    private fun run(source: CommandSourceStack, fileName: String, action: () -> Int): Int = try {
        action()
    } catch (e: NoSuchFileException) {
        source.sendFailure(Component.translatable("contactquests.command.import.missing", fileName))
        0
    } catch (e: Exception) {
        // JSON 写错时，真正的原因和行号在内层异常里。
        source.sendFailure(Component.translatable("contactquests.command.file_error", fileName, e.cause?.message ?: e.message ?: e.toString()))
        ContactQuests.LOGGER.warn("Could not process {}", fileName, e)
        0
    }
}
