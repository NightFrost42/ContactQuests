package com.creeperyang.contactquests.client.util

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.mixin.PostcardEditScreenAccessor
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.flechazo.contact.client.gui.screen.PostcardEditScreen
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.world.entity.player.Player
import net.neoforged.api.distmarker.Dist
import net.neoforged.api.distmarker.OnlyIn
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.minecraft.network.chat.Component
import java.lang.reflect.Field
import java.lang.reflect.Method
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.HoverEvent

@OnlyIn(Dist.CLIENT)
object PostcardAutoFiller : BaseAutoFiller<String>() {

    fun schedule(task: PostcardTask) {
        schedule(task.getResolvedText(ClientQuestFile.INSTANCE.selfTeamData, Minecraft.getInstance().player))
    }

    private var currentIndex = 0
    private var typingTimer = 0
    private var typingSpeed = 0
    private var targetText = ""
    private var failedAttempts = 0

    private var cachedHelperField: Field? = null
    private var cachedPageField: Field? = null
    private var cachedSelectAllMethod: Method? = null
    private var cachedInsertTextMethod: Method? = null
    private var cachedRefreshMethod: Method? = null

    override val checkContainerId: Boolean = false

    override val maxTimeoutTicks: Int = 100

    override fun resetState() {
        targetText = taskData ?: ""
        typingSpeed = ContactConfig.autoFillSpeed.get()
        currentIndex = 0
        typingTimer = 0
        failedAttempts = 0
        actionDelay = 10
        clearReflectionCache()
    }

    override fun isValidScreen(screen: Screen?): Boolean {
        return screen is PostcardEditScreen
    }

    @SubscribeEvent
    override fun onClientTick(event: ClientTickEvent.Post) {
        super.onClientTick(event)
    }

    /** 自动填写失败时，让玩家点一下就能复制正文，再自己粘贴到明信片上。 */
    override fun manualHelp(): Component? {
        val text = targetText.ifBlank { return null }
        return Component.translatable("contactquests.autofill.copy_text").withStyle { style ->
            style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, text))
                .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("contactquests.autofill.copy_text.hint")))
        }
    }

    /** 界面可能还没准备好，先重试约 3 秒，仍不行才停止。 */
    private fun retryOrStop(player: Player) {
        if (++failedAttempts > 60) stop(player, Component.translatable("contactquests.autofill.failed"))
    }

    override fun runLogic(mc: Minecraft, player: Player, screen: Screen) {
        val textBox = (screen as? PostcardEditScreenAccessor)?.`contactQuests$getTextBox`()
        if (textBox == null) {
            retryOrStop(player)
            return
        }
        if (targetText.length >= 1024 ||
            mc.font.wordWrapHeight(targetText, textBox.width) > textBox.height * mc.font.lineHeight / 12
        ) {
            player.sendSystemMessage(Component.translatable("contactquests.postcard.text_too_long"))
            finishTask("正文超出明信片容量，保留原卡")
            return
        }

        if (typingSpeed <= 0) {
            if (fillContentInstant(textBox)) finishTask("瞬间填充完成") else retryOrStop(player)
        } else {
            processTyping(player, textBox)
        }
    }

    private fun processTyping(player: Player, textBox: Any) {
        try {
            if (cachedHelperField == null) {
                if (!initializeReflection(textBox)) {
                    retryOrStop(player)
                    return
                }
                clearTextBox(textBox)
            }

            // 在向草稿插入下一字符前，校验当前页内容以感知玩家手工修改。
            if (cachedPageField?.get(textBox) != targetText.substring(0, currentIndex)) {
                finishTask("玩家已修改正文，停止自动填写")
                return
            }

            typingTimer++
            if (typingTimer < typingSpeed) return
            typingTimer = 0

            if (currentIndex >= targetText.length) {
                finishTask("打字完成")
                return
            }

            val nextIndex = targetText.offsetByCodePoints(currentIndex, 1)
            val charToType = targetText.substring(currentIndex, nextIndex)
            val helperObj = cachedHelperField!![textBox]
            if (helperObj != null) {
                cachedInsertTextMethod?.invoke(helperObj, charToType)
            }

            val currentProgressText = targetText.substring(0, nextIndex)
            if (cachedPageField?.get(textBox) != currentProgressText) {
                stop(player, Component.translatable("contactquests.autofill.failed"))
                return
            }
            triggerRefresh(textBox)
            currentIndex = nextIndex

        } catch (e: Exception) {
            ContactQuests.error("PostcardAutoFiller: 打字过程出错", e)
            stop(player, Component.translatable("contactquests.autofill.failed"))
        }
    }

    private fun fillContentInstant(textBox: Any): Boolean {
        try {
            if (cachedHelperField == null && !initializeReflection(textBox)) return false

            val helperObj = cachedHelperField!![textBox]
            if (helperObj != null) {
                cachedSelectAllMethod?.invoke(helperObj)
                cachedInsertTextMethod?.invoke(helperObj, targetText)
            }

            if (cachedPageField?.get(textBox) != targetText) return false
            triggerRefresh(textBox)
            return true

        } catch (e: Exception) {
            ContactQuests.error("PostcardAutoFiller: 瞬间写入出错", e)
        }
        return false
    }

    private fun initializeReflection(textBox: Any): Boolean {
        try {
            var clazz: Class<*>? = textBox.javaClass
            while (clazz != null) {
                try {
                    val f = clazz.getDeclaredField("textInputUtil")
                    f.isAccessible = true
                    cachedHelperField = f
                    break
                } catch (e: NoSuchFieldException) {
                    clazz = clazz.superclass
                }
            }

            if (cachedHelperField == null) return false

            val helperObj = cachedHelperField!![textBox] ?: return false
            val helperClass = helperObj.javaClass

            cachedSelectAllMethod = helperClass.getMethod("selectAll")
            cachedInsertTextMethod = helperClass.getMethod("insertText", String::class.java)

            try {
                val p = textBox.javaClass.getDeclaredField("page")
                p.isAccessible = true
                cachedPageField = p
            } catch (_: NoSuchFieldException) { /* 兼容不包含该字段的版本或自定义控件 */ }

            try {
                cachedRefreshMethod = textBox.javaClass.getMethod("shouldRefresh")
            } catch (ignored: NoSuchMethodException) {}

            return true
        } catch (e: Exception) {
            ContactQuests.error("反射初始化异常", e)
            return false
        }
    }

    private fun triggerRefresh(textBox: Any) {
        try {
            cachedRefreshMethod?.invoke(textBox) ?: run {
                val modifiedField = textBox.javaClass.getDeclaredField("isModified")
                modifiedField.isAccessible = true
                modifiedField.setBoolean(textBox, true)
            }
        } catch (ignored: Exception) {}
    }

    private fun clearTextBox(textBox: Any) {
        try {
            val helperObj = cachedHelperField!![textBox]
            if (helperObj != null) {
                cachedSelectAllMethod?.invoke(helperObj)
                cachedInsertTextMethod?.invoke(helperObj, "")
            }
        } catch (ignored: Exception) {}
    }

    private fun clearReflectionCache() {
        cachedHelperField = null
        cachedPageField = null
        cachedSelectAllMethod = null
        cachedInsertTextMethod = null
        cachedRefreshMethod = null
    }
}
