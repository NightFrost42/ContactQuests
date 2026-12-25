package com.creeperyang.contactquests.config

import com.creeperyang.contactquests.client.gui.PostcardStyleScreen
import com.creeperyang.contactquests.client.gui.PostcardTextScreen
import com.creeperyang.contactquests.client.gui.RecipientSelectionScreen
import com.creeperyang.contactquests.utils.PostcardUtils
import dev.ftb.mods.ftblibrary.config.ConfigCallback
import dev.ftb.mods.ftblibrary.config.ConfigGroup
import dev.ftb.mods.ftblibrary.config.ConfigValue
import dev.ftb.mods.ftblibrary.config.StringConfig
import dev.ftb.mods.ftblibrary.ui.Widget
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import net.minecraft.network.chat.Component

/** 收件人或寄件人：从任务书里用过的名字中选，也可以输入新的。 */
class RecipientConfig : StringConfig() {
    override fun onClicked(clicked: Widget, button: MouseButton, callback: ConfigCallback) {
        RecipientSelectionScreen(this, callback).openGui()
    }

    override fun getStringForGUI(v: String?): Component = Component.literal(v.orEmpty())
}

/** 明信片款式。[blankKey] 是不指定款式时显示的名称。 */
class PostcardStyleConfig(private val blankKey: String) : ConfigValue<String>() {
    private fun nameOf(style: String?): Component =
        if (style.isNullOrEmpty()) Component.translatable(blankKey) else PostcardUtils.styleName(style)

    override fun getStringForGUI(v: String?): Component = nameOf(v)

    override fun onClicked(widget: Widget, button: MouseButton, callback: ConfigCallback) {
        PostcardStyleScreen(::nameOf) {
            value = it
            callback.save(true)
        }.openGui()
    }
}

/** 明信片正文。文件里用 `\n` 表示换行，编辑时直接换行即可。 */
class PostcardTextConfig(private val style: PostcardStyleConfig) : StringConfig() {
    override fun getStringForGUI(v: String?): Component =
        Component.literal(v.orEmpty().replace("\\n", "\n").replace("\n", " ↵ "))

    override fun onClicked(clicked: Widget, button: MouseButton, callback: ConfigCallback) {
        PostcardTextScreen(value.orEmpty().replace("\\n", "\n"), style.value.orEmpty()) { text ->
            if (text != null) value = text.replace("\n", "\\n")
            callback.save(text != null)
        }.openGui()
    }
}

/** 任务和奖励共用的款式与正文两项设置。 */
fun ConfigGroup.addPostcard(blankKey: String, style: String, setStyle: (String) -> Unit, text: String, setText: (String) -> Unit, order: Int) {
    val styles = PostcardStyleConfig(blankKey)
    add("postcard_style", styles, style, setStyle, "").setNameKey("contactquest.task.postcard.style").setOrder(order)
    add("postcard_text", PostcardTextConfig(styles), text, setText, "").setNameKey("contactquest.task.postcard.text").setOrder(order + 1)
}
