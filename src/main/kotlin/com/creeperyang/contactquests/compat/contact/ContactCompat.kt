package com.creeperyang.contactquests.compat.contact

import com.creeperyang.contactquests.ContactQuests
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.fml.ModList
import java.util.concurrent.ConcurrentHashMap
import net.minecraftforge.server.ServerLifecycleHooks

/**
 * 不限制 Contact 的版本，改为在它更新后逐项检查。对不上的功能单独停用并说明原因，
 * 游戏照常运行，未送达的邮件和存档原样保留。
 */
object ContactCompat {
    /** [mixins] 是该功能必须接入的注入；其余功能只在实际调用出错时停用。 */
    enum class Feature(vararg val mixins: String) {
        SENDING("PostboxEnquiryMixin"),
        RECIPIENTS("PostboxRecipientsMixin"),
        MAILBOX("MailboxBlockEntityMixin", "MailboxBlockMixin", "PlayerMailboxDataMixin"),
        DELIVERY,
        CHOICE,
        REPLIES,
        CARDS,
        AUTO_FILL
    }

    private val targets = listOf(
        "com.flechazo.contact.helper.NetworkHelper",
        "com.flechazo.contact.common.block.MailboxBlock",
        "com.flechazo.contact.common.tileentity.MailboxBlockEntity",
        "com.flechazo.contact.common.storage.PlayerMailboxData"
    )
    private val disabled = ConcurrentHashMap<Feature, String>()

    private val contactVersion: String
        get() = ModList.get().getModContainerById("contact").map { it.modInfo.version.toString() }.orElse("?")

    /** 启动时主动加载被注入的类，不等玩家用到才发现问题。 */
    fun check() {
        targets.forEach { name ->
            try {
                Class.forName(name, false, javaClass.classLoader)
            } catch (_: ClassNotFoundException) {
            } catch (_: LinkageError) {
            }
        }
        if (!ContactMixinPlugin.isLoaded()) return
        Feature.entries.forEach { feature ->
            val missing = feature.mixins.filterNot(ContactMixinPlugin::isActive)
            if (missing.isNotEmpty()) disabled.putIfAbsent(feature, "not applied: " + missing.joinToString())
        }
        if (disabled.isNotEmpty()) ContactQuests.error(
            "Contact %s has changed parts that ContactQuests relies on. The game keeps running and no mail is lost, " +
                "but these features are off until ContactQuests is updated: %s", contactVersion, disabled
        )
    }

    @JvmStatic
    fun isAvailable(feature: Feature): Boolean = !disabled.containsKey(feature)

    /** 调用会用到 Contact 的代码。Contact 的类或方法已经改变时停用该功能并返回 [fallback]，不让错误中断服务器。 */
    @JvmStatic
    inline fun <T> call(feature: Feature, fallback: T, action: () -> T): T =
        if (isAvailable(feature)) attempt(feature, fallback, action) else fallback

    /** 与 [call] 相同，但功能停用后仍会执行。用于清理归属、拒收未知收件人这类停用后也不能省的步骤。 */
    @JvmStatic
    inline fun <T> attempt(feature: Feature, fallback: T, action: () -> T): T = try {
        action()
    } catch (error: LinkageError) {
        disable(feature, error)
        fallback
    }

    fun disable(feature: Feature, cause: Throwable) {
        if (disabled.putIfAbsent(feature, cause.toString()) != null) return
        ContactQuests.error(
            "Contact %s has changed; %s is off until ContactQuests is updated. Undelivered mail is kept.",
            contactVersion, feature.name.lowercase(), cause
        )
        val server = ServerLifecycleHooks.getCurrentServer() ?: return
        server.execute { server.playerList.players.forEach(::notifyAdmin) }
    }

    /** 告诉管理员哪些功能被停用。 */
    fun notifyAdmin(player: ServerPlayer) {
        if (disabled.isEmpty() || !player.hasPermissions(2) && !player.server.isSingleplayerOwner(player.gameProfile)) return
        player.sendSystemMessage(unavailable(disabled.keys))
    }

    fun unavailable(features: Collection<Feature>): MutableComponent {
        val names = Component.empty()
        features.sorted().forEachIndexed { index, feature ->
            if (index > 0) names.append(" / ")
            names.append(Component.translatable("contactquests.compat.feature." + feature.name.lowercase()))
        }
        return Component.translatable("contactquests.compat.unavailable", contactVersion, names).withStyle(ChatFormatting.GOLD)
    }
}
