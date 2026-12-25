package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.config.ErrorSolveType
import com.flechazo.contact.common.item.PostcardItem
import net.minecraft.world.item.ItemStack

/** 整合包没有给 NPC 写回信时用的文字，跟随玩家的语言。 */
internal object DefaultReplies {
    /** 2.3.0 之前的默认回信是 `Hello World!`，已经写进了许多配置文件。 */
    fun isDefault(text: String) = text == "<default>" || text == "Hello World!"

    /** AI NPC 到了今天的回信上限，信和物品原样退回时附的话。 */
    fun tooManyLetters(language: String) =
        if (language.startsWith("zh")) "今天的信太多了，我实在写不动了。先把信还给你，明天再寄来吧。"
        else "So many letters today that my hand is sore. I am sending yours back, so please write again tomorrow."

    fun text(type: ErrorSolveType, received: List<ItemStack>, language: String): String {
        val chinese = language.startsWith("zh")
        val onlyLetters = received.isNotEmpty() && received.all { it.item is PostcardItem }
        return when (type) {
            ErrorSolveType.NOW -> when {
                onlyLetters && chinese -> "你的信我看过了，还给你留作纪念。"
                onlyLetters -> "I have read your letter. Here it is back, as a keepsake."
                chinese -> "你寄来的东西我这里用不上，先寄还给你。"
                else -> "I have no use for what you sent me, so here it is back."
            }
            ErrorSolveType.SAVE -> when {
                onlyLetters && chinese -> "你的信我收到了，会好好留着。"
                onlyLetters -> "Your letter has arrived. I will keep it safe."
                chinese -> "东西收到了。我暂时用不上，先替你收着。"
                else -> "Your mail has arrived. I have no use for it right now, so I will keep it for you."
            }
            ErrorSolveType.WITHREWARDS -> if (chinese) "你之前寄来的东西，这次一起还给你。" else "Here is what you sent me before, together with this mail."
            ErrorSolveType.DISCARD -> if (chinese) "你寄来的东西我这里用不上，已经处理掉了。" else "I had no use for what you sent me and got rid of it."
        }
    }
}
