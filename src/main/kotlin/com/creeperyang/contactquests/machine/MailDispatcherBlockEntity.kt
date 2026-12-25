package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.data.MailSender
import com.creeperyang.contactquests.data.TaskMailAllocator
import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.registry.ModMachines
import com.flechazo.contact.common.block.PostboxBlock
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbteams.api.Team
import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState

/** 寄件台：把送进来的货物打包，从旁边的公共邮筒替队伍寄给 NPC。只寄现在有任务需要的东西。 */
class MailDispatcherBlockEntity(pos: BlockPos, state: BlockState) :
    MailMachineBlockEntity(ModMachines.DISPATCHER_ENTITY.get(), pos, state, SLOTS) {

    /** 散装货物、没写地址的包裹和 Contact 邮件寄给谁。 */
    var recipient = ""
        private set
    private var powered = false

    /** 收到过红石信号，不等凑齐就寄。 */
    private var push = false
    private var goodsChanged = 0L
    private var nextCheck = 0L

    fun setRecipient(name: String) {
        recipient = name.trim().take(MAX_NAME)
        inventoryChanged()
    }

    /** 红石信号由弱变强时寄一次。 */
    fun signal(on: Boolean) {
        if (on == powered) return
        powered = on
        if (on) push = true
        nextCheck = 0L
        setChanged()
    }

    override fun inventoryChanged() {
        super.inventoryChanged()
        goodsChanged = level?.gameTime ?: 0L
        nextCheck = 0L
    }

    override fun serverTick(level: ServerLevel) {
        if (level.gameTime < nextCheck) return
        val idle = inventory.getItem(PARCEL).isEmpty && GOODS.all { inventory.getItem(it).isEmpty }
        nextCheck = if (idle) Long.MAX_VALUE else level.gameTime + INTERVAL
        if (!idle) run(level)
        push = false
    }

    override fun work(level: ServerLevel, team: Team): MachineStatus {
        val shipping = shipping(level, team) ?: return MachineStatus(MachineState.NO_TEAM)
        if (neighbors(level).none { (_, state) -> state.block is PostboxBlock }) return MachineStatus(MachineState.NO_POSTBOX)
        // 整件的邮件寄不出去时，散装货物照常寄。
        val parcel = sendParcel(shipping)
        val goods = sendGoods(shipping)
        return parcel ?: goods
    }

    private fun shipping(level: ServerLevel, team: Team): MailShipping? {
        DataManager.ensureTargetsFresh()
        val data = ServerQuestFile.INSTANCE?.getOrCreateTeamData(team) ?: return null
        val id = placer?.takeIf { it in team.members } ?: team.owner
        return MailShipping(level, data, MailSender(level, id, level.server.playerList.getPlayer(id), quiet = true))
    }

    /** 寄出整件格里的邮件。寄出或没有邮件时返回 null，否则说明原因，邮件原样留着。 */
    private fun sendParcel(shipping: MailShipping): MachineStatus? {
        val stack = inventory.getItem(PARCEL)
        if (stack.isEmpty) return null
        val parcel = AddressedParcel.read(stack) ?: return MachineStatus(MachineState.NOT_MAIL)
        val address = parcel.address.ifBlank { recipient }
        val npc = DataManager.findNpc(shipping.level, address)
        problem(address, npc)?.let { return it }
        if ((parcel.items + stack).any(ChoiceRewardSavedData::hasChoiceMarker)) return MachineStatus(MachineState.BY_HAND)
        // 有一部分用得上就整件寄出，用不上的由收件人按寄错处理；整件都用不上就不寄。
        if (!DataManager.demand(shipping.sender, shipping.data, stack, parcel.items, npc!!).wanted) return MachineStatus(MachineState.NOT_NEEDED, npc)
        val mails = if (parcel.sealed) listOf(PackedMail(stack.copy(), parcel.items)) else {
            val packing = Packing.pack(parcel.items, ::stock)
            if (packing.missing > 0) return MachineStatus(MachineState.WRAPPING, packing.missing)
            use(packing)
            packing.mails
        }
        inventory.setItem(PARCEL, ItemStack.EMPTY)
        ship(shipping, npc, mails)
        return null
    }

    /** 寄出散装货物里用得上的数量，多余的留在台子里。 */
    private fun sendGoods(shipping: MailShipping): MachineStatus {
        val npc = DataManager.findNpc(shipping.level, recipient)
        problem(recipient, npc)?.let { return it }
        val slots = GOODS.filter { !inventory.getItem(it).isEmpty }
        if (slots.isEmpty()) return waiting(shipping, npc!!, null)
        val demand = DataManager.demand(shipping.sender, shipping.data, ItemStack.EMPTY, slots.map(inventory::getItem), npc!!)
        if (!demand.wanted) return MachineStatus(MachineState.NOT_NEEDED, npc)
        if (!push && !demand.completes && !isFull()) return waiting(shipping, npc, demand)
        val packing = Packing.pack(slots.mapIndexed { i, slot -> inventory.getItem(slot).copyWithCount(demand.counts[i]) }.filter { !it.isEmpty }, ::stock)
        if (packing.missing > 0) return MachineStatus(MachineState.WRAPPING, packing.missing)
        slots.forEachIndexed { i, slot -> inventory.removeItem(slot, demand.counts[i]) }
        use(packing)
        ship(shipping, npc, packing.mails)
        return waiting(shipping, npc, null)
    }

    private fun problem(address: String, npc: String?): MachineStatus? = when {
        address.isBlank() -> MachineStatus(MachineState.NO_RECIPIENT)
        npc == null -> MachineStatus(MachineState.UNKNOWN_RECIPIENT, address)
        NpcLlmConfig.npc(npc) != null -> MachineStatus(MachineState.AI_RECIPIENT, npc)
        else -> null
    }

    /** 还在凑货时说明收件人要什么、差多少。 */
    private fun waiting(shipping: MailShipping, npc: String, demand: TaskMailAllocator.Demand?): MachineStatus {
        val task = demand?.left?.entries?.firstOrNull { it.value > 0 }?.let { DataManager.parcelTasks[it.key] }
            ?: DataManager.openParcelTask(shipping.data, npc) ?: return MachineStatus(MachineState.NOT_NEEDED, npc)
        val missing = demand?.left?.get(task.id) ?: TaskMailAllocator.missing(task, shipping.data)
        return MachineStatus(MachineState.WAITING, npc, task.itemName(), missing)
    }

    /** 四格都放了东西，并且不能再多装，或者已经有一会儿没有新货送来。 */
    private fun isFull(): Boolean {
        val goods = GOODS.take(LOOSE).map(inventory::getItem)
        return goods.none { it.isEmpty } && (goods.all { it.count >= it.maxStackSize } || (level?.gameTime ?: 0L) - goodsChanged >= INTERVAL)
    }

    private fun stock(wrap: Wrap) = inventory.getItem(wrapSlot(wrap)).count
    private fun use(packing: Packing) = packing.used.forEach { (wrap, count) -> inventory.removeItem(wrapSlot(wrap), count) }

    private fun ship(shipping: MailShipping, npc: String, mails: List<PackedMail>) {
        shipping.send(npc, mails)
        shipping.level.playSound(null, blockPos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.35f, 1.5f)
    }

    /** 这一格能不能放这种东西，手动放入和机器送入都适用。 */
    fun fits(slot: Int, stack: ItemStack): Boolean = when (slot) {
        PARCEL -> AddressedParcel.read(stack) != null
        in WRAPS -> Wrap.of(stack)?.let(::wrapSlot) == slot
        else -> slot < LOOSE && !AddressedParcel.isMail(stack)
    }

    /** 机器送入 [stack] 时这一格最多收多少。散装货物只收任务还要的数量，所以不会被用不上的东西堵住。 */
    fun accepts(slot: Int, stack: ItemStack): Int {
        if (stack.isEmpty || !ContactConfig.mailAutomation.get()) return 0
        return ContactCompat.call(ContactCompat.Feature.AUTOMATION, 0) {
            when {
                !fits(slot, stack) || slot in GOODS && slot != goodsSlot(stack) -> 0
                slot in GOODS -> minOf(room(slot, stack), wanted(stack))
                slot == PARCEL -> if (inventory.getItem(slot).isEmpty) 1 else 0
                else -> room(slot, stack)
            }
        }
    }

    private fun room(slot: Int, stack: ItemStack): Int {
        val held = inventory.getItem(slot)
        return if (held.isEmpty || ItemStack.isSameItemSameComponents(held, stack)) stack.maxStackSize - held.count else 0
    }

    /** 每种货物同一时刻只往一格里放。机器会逐格试放再相加，几格都答应会让它以为能放进更多。 */
    private fun goodsSlot(stack: ItemStack): Int {
        val open = GOODS.filter { fits(it, stack) && room(it, stack) > 0 }
        return open.firstOrNull { !inventory.getItem(it).isEmpty } ?: open.firstOrNull() ?: -1
    }

    private fun wanted(stack: ItemStack): Int {
        val level = level as? ServerLevel ?: return 0
        // 包装材料先进材料格；放满后，收件人要的正好是它时才当作货物。
        Wrap.of(stack)?.let { if (stock(it) < stack.maxStackSize) return 0 }
        val shipping = shipping(level, findTeam() ?: return 0) ?: return 0
        val npc = DataManager.findNpc(level, recipient) ?: return 0
        if (problem(recipient, npc) != null) return 0
        val goods = GOODS.map(inventory::getItem).filter { !it.isEmpty } + stack
        return DataManager.demand(shipping.sender, shipping.data, ItemStack.EMPTY, goods, npc).counts.last()
    }

    override fun saveAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.saveAdditional(tag, registries)
        tag.putString("Recipient", recipient)
        tag.putBoolean("Powered", powered)
        tag.putBoolean("Push", push)
    }

    override fun loadAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.loadAdditional(tag, registries)
        recipient = tag.getString("Recipient")
        powered = tag.getBoolean("Powered")
        push = tag.getBoolean("Push")
    }

    companion object {
        val GOODS = 0 until 12
        /** 没有升级时可用的货物格数，正好装一个包裹。 */
        const val LOOSE = 4
        val WRAPS = 12 until 15
        const val PARCEL = 15
        const val UPGRADE = 16
        const val SLOTS = 17
        const val MAX_NAME = 64
        private const val INTERVAL = 20L

        internal fun wrapSlot(wrap: Wrap) = WRAPS.first + wrap.ordinal
    }
}
