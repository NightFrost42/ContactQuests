package com.creeperyang.contactquests.compat.contact

import com.creeperyang.contactquests.compat.FeatureGuard
import net.minecraft.network.chat.MutableComponent

/** 不限制 Contact 的版本，改为在它更新后逐项检查，对不上的功能单独停用。 */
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
        AUTO_FILL,
        AUTOMATION
    }

    private val targets = listOf(
        "com.flechazo.contact.helper.NetworkHelper",
        "com.flechazo.contact.common.block.MailboxBlock",
        "com.flechazo.contact.common.tileentity.MailboxBlockEntity",
        "com.flechazo.contact.common.storage.PlayerMailboxData"
    )

    val guard = FeatureGuard<Feature>("contact", "Contact")

    fun check() = guard.check(targets, Feature.entries.associateWith { it.mixins.toList() })

    @JvmStatic
    fun isAvailable(feature: Feature): Boolean = guard.isAvailable(feature)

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

    fun disable(feature: Feature, cause: Throwable) = guard.disable(feature, cause)

    fun unavailable(features: Collection<Feature>): MutableComponent = guard.unavailable(features)
}
