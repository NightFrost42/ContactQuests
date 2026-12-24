package com.creeperyang.contactquests.compat

import com.creeperyang.contactquests.ContactQuests
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.ConcurrentHashMap
import net.minecraftforge.fml.ModList
import net.minecraftforge.server.ServerLifecycleHooks

/**
 * 依赖的模组更新后，找出对不上的功能并单独停用，同时告诉管理员。
 * 游戏照常运行，未送达的邮件、任务进度和存档原样保留。
 */
class FeatureGuard<F : Enum<F>>(private val modId: String, private val modName: String) {
    val disabled = ConcurrentHashMap<F, String>()

    private val mod: String
        get() = modName + " " + ModList.get().getModContainerById(modId).map { it.modInfo.version.toString() }.orElse("?")

    /** 启动时主动加载被注入的类 [targets]，不等玩家用到才发现问题，再核对每个功能需要的注入。 */
    fun check(targets: List<String>, features: Map<F, List<String>>) {
        targets.forEach { name ->
            try {
                Class.forName(name, false, javaClass.classLoader)
            } catch (_: ClassNotFoundException) {
            } catch (_: LinkageError) {
            }
        }
        if (!OptionalMixinPlugin.isLoaded()) return
        features.forEach { (feature, mixins) ->
            val missing = mixins.filterNot(OptionalMixinPlugin::isActive)
            if (missing.isNotEmpty()) disabled.putIfAbsent(feature, "not applied: " + missing.joinToString())
        }
        if (disabled.isNotEmpty()) ContactQuests.error(
            "%s has changed parts that ContactQuests relies on. The game keeps running and no mail is lost, " +
                "but these features are off until ContactQuests is updated: %s", mod, disabled
        )
    }

    fun isAvailable(feature: F): Boolean = !disabled.containsKey(feature)

    fun disable(feature: F, cause: Throwable) {
        if (disabled.putIfAbsent(feature, cause.toString()) != null) return
        ContactQuests.error(
            "%s has changed; %s is off until ContactQuests is updated. Undelivered mail is kept.",
            mod, feature.name.lowercase(), cause
        )
        val server = ServerLifecycleHooks.getCurrentServer() ?: return
        server.execute { server.playerList.players.forEach(::notifyAdmin) }
    }

    /** 告诉管理员哪些功能被停用。 */
    fun notifyAdmin(player: ServerPlayer) {
        if (disabled.isEmpty() || !player.hasPermissions(2) && !player.server.isSingleplayerOwner(player.gameProfile)) return
        player.sendSystemMessage(unavailable(disabled.keys))
    }

    fun unavailable(features: Collection<F>): MutableComponent {
        val names = Component.empty()
        features.sorted().forEachIndexed { index, feature ->
            if (index > 0) names.append(" / ")
            names.append(Component.translatable("contactquests.compat.feature." + feature.name.lowercase()))
        }
        return Component.translatable("contactquests.compat.unavailable", mod, names).withStyle(ChatFormatting.GOLD)
    }
}
