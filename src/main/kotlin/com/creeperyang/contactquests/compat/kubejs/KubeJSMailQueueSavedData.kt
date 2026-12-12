package com.creeperyang.contactquests.compat.kubejs

import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.data.DeliveryQueue
import com.creeperyang.contactquests.data.MailHistorySavedData
import com.creeperyang.contactquests.data.MailKind
import com.creeperyang.contactquests.data.MailRecord
import com.creeperyang.contactquests.data.MailState
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.saveddata.SavedData
import java.util.*

class KubeJSMailQueueSavedData : SavedData() {
    private val queue = DeliveryQueue<PendingMail>({ it.teamId }) { it.playerUUID }

    private fun enqueue(mail: PendingMail) = queue.add(mail, mail.ticksLeft)

    internal fun active(player: UUID, team: UUID?) = queue.records(player, team) {
        MailRecord(MailKind.NPC, MailState.TRANSIT, it.mail.recipient, ticks = queue.remaining(it))
    }

    data class PendingMail(
        val playerUUID: UUID,
        val recipient: String,
        val items: List<ItemStack>,
        var ticksLeft: Int,
        val isPostcard: Boolean,
        val isRedPacket: Boolean,
        val originalItems: List<ItemStack>? = null,
        val teamId: UUID? = null
    )

    companion object {
        private const val TAG_MAILS = "PendingMails"

        fun get(level: ServerLevel): KubeJSMailQueueSavedData {
            return level.server.overworld().dataStorage.computeIfAbsent(
                Factory(
                    ::KubeJSMailQueueSavedData,
                    ::load
                ), "contactquests_kubejs_mail_queue"
            )
        }

        private fun load(tag: CompoundTag, provider: HolderLookup.Provider): KubeJSMailQueueSavedData {
            val data = KubeJSMailQueueSavedData()
            val list = tag.getList(TAG_MAILS, Tag.TAG_COMPOUND.toInt())
            for (i in 0 until list.size) {
                val mailTag = list.getCompound(i)
                val itemsList = mutableListOf<ItemStack>()
                val itemsTag = mailTag.getList("Items", Tag.TAG_COMPOUND.toInt())
                for (j in 0 until itemsTag.size) {
                    itemsList.add(ItemStack.parseOptional(provider, itemsTag.getCompound(j)))
                }

                val originalItems = if (mailTag.contains("OriginalItems", Tag.TAG_LIST.toInt())) {
                    val origTag = mailTag.getList("OriginalItems", Tag.TAG_COMPOUND.toInt())
                    MutableList(origTag.size) { idx -> ItemStack.parseOptional(provider, origTag.getCompound(idx)) }
                        .filter { !it.isEmpty }
                } else {
                    null
                }

                data.enqueue(
                    PendingMail(
                        playerUUID = mailTag.getUUID("PlayerUUID"),
                        recipient = mailTag.getString("Recipient"),
                        items = itemsList,
                        ticksLeft = mailTag.getInt("TicksLeft"),
                        isPostcard = mailTag.getBoolean("IsPostcard"),
                        isRedPacket = mailTag.getBoolean("IsRedPacket"),
                        originalItems = originalItems,
                        teamId = if (mailTag.hasUUID("TeamUUID")) mailTag.getUUID("TeamUUID") else null
                    )
                )
            }
            return data
        }
    }

    override fun save(tag: CompoundTag, provider: HolderLookup.Provider): CompoundTag {
        val list = ListTag()
        queue.all().forEach { ticket ->
            val mail = ticket.mail
            val mailTag = CompoundTag()
            mailTag.putUUID("PlayerUUID", mail.playerUUID)
            mail.teamId?.let { mailTag.putUUID("TeamUUID", it) }
            mailTag.putString("Recipient", mail.recipient)
            mailTag.putInt("TicksLeft", queue.remaining(ticket))
            mailTag.putBoolean("IsPostcard", mail.isPostcard)
            mailTag.putBoolean("IsRedPacket", mail.isRedPacket)

            val itemsTag = ListTag()
            mail.items.forEach { item ->
                itemsTag.add(item.save(provider, CompoundTag()))
            }
            mailTag.put("Items", itemsTag)
            mail.originalItems?.let { originals ->
                val origTag = ListTag()
                originals.filter { !it.isEmpty }.forEach { item ->
                    origTag.add(item.save(provider, CompoundTag()))
                }
                mailTag.put("OriginalItems", origTag)
            }
            list.add(mailTag)
        }
        tag.put(TAG_MAILS, list)
        return tag
    }

    @JvmOverloads
    fun addMail(
        player: Player,
        recipient: String,
        items: List<ItemStack>,
        delay: Int,
        isPostcard: Boolean,
        isRedPacket: Boolean,
        originalItems: List<ItemStack>? = null
    ) {
        enqueue(
            PendingMail(
                player.uuid,
                recipient,
                items.map { it.copy() },
                delay.coerceAtLeast(0),
                isPostcard,
                isRedPacket,
                originalItems?.map { it.copy() },
                FTBTeamsAPI.api().manager.getTeamForPlayerID(player.uuid).orElse(null)?.id
            )
        )
        setDirty()
    }

    fun tick(level: ServerLevel) {
        val players = level.server.playerList
        queue.wake { id, original ->
            val player = players.getPlayer(id) ?: return@wake false
            val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)
            team != null && team.isValid && (original == null || team.id == original)
        }
        if (queue.tick deliver@{ ticket ->
            val mail = ticket.mail
            val player = players.getPlayer(mail.playerUUID) ?: return@deliver 0
            val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)
            // Callbacks and AI tools must use the original team. Never dispatch on a new team.
            if (team == null || !team.isValid || (mail.teamId != null && team.id != mail.teamId)) return@deliver 0
            if (mail.originalItems != null && com.creeperyang.contactquests.llm.NpcLlmConfig.npc(mail.recipient) != null) {
                com.creeperyang.contactquests.llm.NpcLlmService.receiveAfterTasks(
                    player,
                    mail.recipient,
                    mail.originalItems,
                    mail.items
                )
            } else if (mail.isPostcard) {
                DataManager.processPostcardDelivery(
                    player,
                    mail.items.firstOrNull() ?: ItemStack.EMPTY,
                    mail.recipient
                )
            } else if (mail.isRedPacket) {
                DataManager.processRedPacketDelivery(
                    player,
                    mail.items.firstOrNull() ?: ItemStack.EMPTY,
                    mail.recipient
                )
            } else {
                DataManager.processParcelDelivery(player, mail.items, mail.recipient)
            }
            MailHistorySavedData.get(level).record(mail.playerUUID, team.id,
                MailRecord(MailKind.NPC, MailState.DELIVERED, mail.recipient, time = level.gameTime))
            null
        }) setDirty()
    }
}
