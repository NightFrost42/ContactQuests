package com.creeperyang.contactquests.quest.reward

import com.creeperyang.contactquests.config.addPostcard
import com.creeperyang.contactquests.utils.PostcardUtils
import dev.ftb.mods.ftblibrary.config.ConfigGroup
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.icon.ItemIcon
import dev.ftb.mods.ftblibrary.ui.Widget
import dev.ftb.mods.ftblibrary.util.client.PositionedIngredient
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.reward.RewardType
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.neoforged.api.distmarker.Dist
import net.neoforged.api.distmarker.OnlyIn
import java.util.Optional

class PostcardReward(id: Long, quest: Quest) : ParcelRewardBase(id, quest) {

    var postcardStyle: String = ""
    var postcardText: String = ""

    fun interface PostcardTextReplacer {
        fun replace(text: String, player: ServerPlayer): String
    }

    companion object {
        private val defaultReplacers = mutableListOf<PostcardTextReplacer>()
        private val replacers = mutableListOf<PostcardTextReplacer>()

        fun registerReplacer(replacer: PostcardTextReplacer) {
            replacers.add(replacer)
        }

        private fun registerDefault(replacer: PostcardTextReplacer) {
            defaultReplacers.add(replacer)
        }

        fun reset() {
            replacers.clear()
            replacers.addAll(defaultReplacers)
        }

        fun processText(text: String, player: ServerPlayer): String {
            var currentText = text
            for (replacer in replacers) {
                currentText = replacer.replace(currentText, player)
            }
            return currentText
        }

        init {
            registerDefault { text, player ->
                if (text.contains("<team_size>")) {
                    val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)
                    val size = team?.members?.size ?: 1
                    text.replace("<team_size>", size.toString())
                } else {
                    text
                }
            }

            registerDefault { text, player ->
                if (text.contains("<team_name>")) {
                    val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)
                    val name = team?.name?.string ?: "Unknown Team"
                    text.replace("<team_name>", name)
                } else {
                    text
                }
            }

            registerDefault { text, player ->
                if (text.contains("<player_name>")) {
                    text.replace("<player_name>", player.gameProfile.name)
                } else {
                    text
                }
            }

            reset()
        }
    }

    override fun getType(): RewardType = RewardRegistry.POSTCARD

    override fun claim(player: ServerPlayer, notify: Boolean): Boolean {
        val text = if (postcardText.isEmpty()) "" else processText(postcardText.replace("\\n", "\n"), player)
        return distributeItem(player, PostcardUtils.create(PostcardUtils.resolveStyleId(postcardStyle), isEnder, text, targetAddressee))
    }

    override fun writeData(nbt: CompoundTag, provider: HolderLookup.Provider) {
        super.writeData(nbt, provider)
        nbt.putString("postcard_style", postcardStyle)
        nbt.putString("postcard_text", postcardText)
    }

    override fun readData(nbt: CompoundTag, provider: HolderLookup.Provider) {
        super.readData(nbt, provider)
        postcardStyle = nbt.getString("postcard_style")
        postcardText = nbt.getString("postcard_text")
    }

    override fun writeNetData(buffer: RegistryFriendlyByteBuf) {
        super.writeNetData(buffer)
        buffer.writeUtf(postcardStyle)
        buffer.writeUtf(postcardText)
    }

    override fun readNetData(buffer: RegistryFriendlyByteBuf) {
        super.readNetData(buffer)
        postcardStyle = buffer.readUtf()
        postcardText = buffer.readUtf()
    }

    @OnlyIn(Dist.CLIENT)
    override fun fillConfigGroup(config: ConfigGroup) {
        super.fillConfigGroup(config)

        config.addPostcard("contactquest.postcard.default_style", postcardStyle, { postcardStyle = it }, postcardText, { postcardText = it }, 2)
    }

    @OnlyIn(Dist.CLIENT)
    override fun getAltIcon(): Icon {
        if (isContentsHiddenForViewer()) return sealedIcon()
        return ItemIcon.getItemIcon(PostcardUtils.create(PostcardUtils.resolveStyleId(postcardStyle), isEnder))
    }

    @OnlyIn(Dist.CLIENT)
    override fun getAltTitle(): Component {
        if (isContentsHiddenForViewer()) return Component.translatable("contactquests.reward.sealed")
        return Component.translatable(if (isEnder) "item.contact.ender_postcard" else "item.contact.postcard")
    }

    @OnlyIn(Dist.CLIENT)
    override fun getIngredient(widget: Widget): Optional<PositionedIngredient> =
        if (isContentsHiddenForViewer()) Optional.empty() else super.getIngredient(widget)

}
