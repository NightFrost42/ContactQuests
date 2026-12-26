package com.creeperyang.contactquests.command

import com.creeperyang.contactquests.order.OrderBoard
import com.creeperyang.contactquests.order.OrderMarks
import com.creeperyang.contactquests.order.OrderPeriod
import com.creeperyang.contactquests.quest.TagNames
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** `/contactquests admin orders`：查看轮换订单，或者立刻更换一组。 */
internal object OrderCommands {
    private const val MAX_PROBLEMS = 8
    private val clock = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun orders(): LiteralArgumentBuilder<CommandSourceStack> = Commands.literal("orders")
        .executes { list(it.source) }
        .then(Commands.literal("refresh").then(Commands.argument("group", StringArgumentType.string())
            .suggests { _, builder -> SharedSuggestionProvider.suggest(OrderBoard.current?.names().orEmpty().map(StringArgumentType::escapeIfRequired), builder) }
            .executes { refresh(it.source, StringArgumentType.getString(it, "group")) }))

    private fun list(source: CommandSourceStack): Int {
        val board = OrderBoard.current
        val rows = board?.rows().orEmpty()
        if (rows.isEmpty()) source.say(text("none").withStyle(ChatFormatting.GRAY))
        rows.forEach { row ->
            source.say(text("group", Component.literal(row.name).withStyle(ChatFormatting.GOLD), next(row)))
            source.say(Component.literal("- ").append(TagNames.join(row.open.map { AdminCommands.link(it, source) })))
            if (row.closed > 0) source.say(Component.literal("- ").append(text("closed", row.closed)).withStyle(ChatFormatting.GRAY))
            problems(source, row.name, row.problems)
        }
        board?.problems?.forEach { (name, found) -> problems(source, name, found) }
        return rows.size
    }

    private fun next(row: OrderBoard.Row): Component {
        val at = if (row.period.inGame) text("day", row.due / OrderPeriod.DAY + 1)
            else text("time", clock.format(Instant.ofEpochMilli(row.due).atZone(ZoneId.systemDefault())))
        return Component.translatable("contactquests.command.orders.next", at, OrderMarks.duration(row.secondsLeft))
    }

    private fun refresh(source: CommandSourceStack, name: String): Int {
        val board = OrderBoard.current
        if (board == null || name !in board.names()) {
            source.sendFailure(text("unknown", name))
            return 0
        }
        val errors = board.refresh(name)
        if (errors.isNotEmpty()) {
            problems(source, name, errors)
            return 0
        }
        source.sendSuccess({ text("refreshed", name) }, true)
        return 1
    }

    private fun problems(source: CommandSourceStack, name: String, found: List<String>) {
        if (found.isEmpty()) return
        source.sendFailure(text("problems", name, found.size))
        found.take(MAX_PROBLEMS).forEach { source.sendFailure(Component.literal("- $it")) }
        if (found.size > MAX_PROBLEMS) source.sendFailure(Component.translatable("contactquests.command.import.more", found.size - MAX_PROBLEMS))
    }

    private fun text(key: String, vararg values: Any): MutableComponent = Component.translatable("contactquests.command.orders.$key", *values)
    private fun CommandSourceStack.say(message: Component) = sendSuccess({ message }, false)
}
