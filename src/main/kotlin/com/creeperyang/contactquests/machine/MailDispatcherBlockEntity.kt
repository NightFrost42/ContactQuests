package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.data.MailSender
import com.creeperyang.contactquests.data.TaskMailAllocator
import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.quest.task.ParcelTask
import com.creeperyang.contactquests.registry.ModMachines
import com.flechazo.contact.common.block.PostboxBlock
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbteams.api.Team
import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Container
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState

/** 寄件台：把送进来的货物打包，从旁边的公共邮筒替队伍寄给 NPC。只寄现在有任务需要的东西。 */
class MailDispatcherBlockEntity(pos: BlockPos, state: BlockState) :
    MailMachineBlockEntity(ModMachines.DISPATCHER_ENTITY.get(), pos, state, SLOTS) {

    /** 散装货物、没写地址的包裹和 Contact 邮件寄给谁。 */
    var recipient = ""
        private set
    /** 以下三项只在装了派件升级时有用：先寄哪个任务、是否等货物齐了才寄，以及轮流时上一次寄给的任务。 */
    var strategy = DispatchStrategy.BOOK
        private set
    var onlyComplete = false
        private set
    private var lastTask = 0L
    private var powered = false

    /** 收到过红石信号，不等凑齐就寄。 */
    private var push = false
    private var goodsChanged = 0L
    private var nextCheck = 0L

    /** 界面或 Jade 最后一次询问情况的时间，用来在没有货物时也更新说明。 */
    private var watched = Long.MIN_VALUE / 2


    fun setRecipient(name: String) {
        recipient = name.trim().take(MAX_NAME)
        inventoryChanged()
    }

    fun setStrategy(value: DispatchStrategy, wait: Boolean) {
        strategy = value
        onlyComplete = wait
        inventoryChanged()
    }

    /** 从手里装上派件升级。不是队员或者已经装了时返回 false。 */
    fun install(player: ServerPlayer, stack: ItemStack): Boolean {
        if (upgraded || player.uuid !in findTeam()?.members.orEmpty()) return false
        inventory.setItem(UPGRADE, stack.consumeAndReturn(1, player))
        level?.playSound(null, blockPos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.7f, 1f)
        return true
    }

    private val upgraded get() = isUpgraded(inventory)

    override fun createMenu(id: Int, inventory: Inventory, player: ServerPlayer, team: Component) =
        DispatcherMenu(id, inventory, this.inventory, this, team, emptyList())

    override fun writeMenu(buffer: RegistryFriendlyByteBuf, player: ServerPlayer) {
        val names = DispatcherMenu.recipients(player)
        buffer.writeVarInt(names.size)
        names.forEach(buffer::writeUtf)
    }

    override fun view(level: ServerLevel): MachineView {
        // 刚开始有人看时立刻更新，之后跟着平时的节奏。
        if (level.gameTime - watched > INTERVAL) nextCheck = 0L
        watched = level.gameTime
        val base = super.view(level)
        return MachineView(base.lines, base.quest, recipient, strategy, onlyComplete, ContactConfig.automationNeedsWrapping.get())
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
        val sleeping = idle && level.gameTime - watched > INTERVAL
        nextCheck = if (sleeping) Long.MAX_VALUE else level.gameTime + INTERVAL
        if (!sleeping) run(level)
        push = false
    }

    override fun work(level: ServerLevel, team: Team): MachineStatus {
        val shipping = shipping(level, team) ?: return MachineStatus(MachineState.NO_TEAM)
        if (neighbors(level).none { (_, state) -> state.block is PostboxBlock }) return MachineStatus(MachineState.NO_POSTBOX)
        // 整件的邮件寄不出去时，散装货物照常寄。
        val parcel = sendParcel(shipping)
        val goods = if (upgraded) sendChosen(shipping) else sendGoods(shipping)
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
        if (upgraded && !parcel.sealed && parcel.address.isBlank()) return unpack(shipping, parcel)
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

    /** 没写地址的包裹，由派件升级拆开分给各个任务。每种东西都有任务要，并且全都放得下时才拆。 */
    private fun unpack(shipping: MailShipping, parcel: AddressedParcel): MachineStatus? {
        if (parcel.items.any(ChoiceRewardSavedData::hasChoiceMarker)) return MachineStatus(MachineState.BY_HAND)
        val plan = plan(shipping)
        if (parcel.items.any { plan.assign(listOf(it), strategy, lastTask).isEmpty() }) return MachineStatus(MachineState.UNWANTED)
        val goods = GOODS.map { inventory.getItem(it).copy() }.toMutableList()
        for (item in parcel.items) {
            val rest = item.copy()
            goods.filter { ItemStack.isSameItemSameComponents(it, rest) }.forEach {
                val moved = minOf(rest.count, it.maxStackSize - it.count)
                it.grow(moved)
                rest.shrink(moved)
            }
            if (rest.isEmpty) continue
            val free = goods.indexOfFirst { it.isEmpty }
            if (free < 0) return MachineStatus(MachineState.NO_ROOM)
            goods[free] = rest
        }
        inventory.setItem(PARCEL, ItemStack.EMPTY)
        goods.forEachIndexed { slot, stack -> inventory.setItem(slot, stack) }
        return null
    }

    private fun plan(shipping: MailShipping) = DispatchPlan.of(shipping.data, shipping.level.gameTime)

    /** 按升级的顺序找第一个可以寄的任务，直接寄给它，不再经过挑选。 */
    private fun sendChosen(shipping: MailShipping): MachineStatus {
        val plan = plan(shipping)
        val slots = GOODS.filter { !inventory.getItem(it).isEmpty }
        val goods = slots.map(inventory::getItem)
        val shipments = plan.assign(goods, strategy, lastTask)
        val crowded = slots.size == GOODS.count() && isSettled()
        val chosen = shipments.firstOrNull { isReady(it, goods, crowded) }
        if (chosen == null) {
            return if (goods.isNotEmpty() && shipments.isEmpty()) MachineStatus(MachineState.UNWANTED).also { skipped(plan, it) }
            else explain(plan, shipments.firstOrNull())
        }
        val size = Wrap.PAPER.capacity
        // 没凑齐时只寄满的包裹；凑齐时，同一个收件人的其他任务可以一起装进剩下的格子。
        val main = if (chosen.isComplete) chosen else chosen.first(size)
        var room = Math.floorMod(-main.parts.size, size)
        val load = listOf(main) + shipments.filter {
            val joins = it !== chosen && it.task.targetAddressee == chosen.task.targetAddressee && it.isComplete && it.parts.size <= room
            if (joins) room -= it.parts.size
            joins
        }
        return ship(shipping, goods, slots, load) ?: ship(shipping, goods, slots, listOf(main))
            ?: MachineStatus(MachineState.WRAPPING, pack(goods, listOf(main)).missing).also { describe(plan, it, chosen.task) }
    }

    private fun pack(goods: List<ItemStack>, load: List<Shipment>) =
        Packing.pack(load.flatMap { it.parts }.map { goods[it.index].copyWithCount(it.count) }, ::stock)

    /** 材料不够时返回 null，什么都不动。 */
    private fun ship(shipping: MailShipping, goods: List<ItemStack>, slots: List<Int>, load: List<Shipment>): MachineStatus? {
        val packing = pack(goods, load)
        if (packing.missing > 0) return null
        load.flatMap { it.parts }.forEach { inventory.removeItem(slots[it.index], it.count) }
        use(packing)
        lastTask = load.first().task.id
        val tasks = load.flatMap { part -> part.parts.map { part.task } }.iterator()
        ship(shipping, load.first().task.targetAddressee, packing.mails) { mail ->
            mail.items.map { item ->
                val taken = TaskMailAllocator.deliver(shipping.sender, shipping.data, tasks.next(), item, mail.mail)
                item.copyWithCount(item.count - taken.toInt())
            }.filter { !it.isEmpty }
        }
        return explain(plan(shipping), null)
    }

    /** 凑齐就寄。没凑齐时，装满一个包裹、收到红石信号，或者格子全占满了才寄；“齐了才寄”只放过一个包裹装不下的任务。 */
    private fun isReady(shipment: Shipment, goods: List<ItemStack>, crowded: Boolean): Boolean {
        if (shipment.isComplete) return true
        val size = Wrap.PAPER.capacity
        val stacks = shipment.first(size).parts
        val full = stacks.size == size && (isSettled() || stacks.all { it.count >= goods[it.index].maxStackSize })
        return if (onlyComplete) full && shipment.missing > stacks.sumOf { goods[it.index].maxStackSize } else full || push || crowded
    }

    /** 说明接下来寄给谁、哪个任务、还差什么。 */
    private fun explain(plan: DispatchPlan, waiting: Shipment?): MachineStatus {
        val (task, missing) = waiting?.let { it.task to it.missing - it.amount } ?: plan.next(strategy, lastTask)
            ?: return MachineStatus(if (strategy == DispatchStrategy.PINNED) MachineState.NO_PINNED else MachineState.NO_TASK).also { skipped(plan, it) }
        return MachineStatus(MachineState.WAITING, task.targetAddressee, task.itemName(), missing).also { describe(plan, it, task) }
    }

    private fun describe(plan: DispatchPlan, status: MachineStatus, task: ParcelTask) {
        status.quest = task.quest.id
        skipped(plan, status)
    }

    private fun skipped(plan: DispatchPlan, status: MachineStatus) {
        if (plan.undecided > 0) status.note("undecided", plan.undecided)
        if (plan.personal > 0) status.note("personal", plan.personal)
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
        return goods.none { it.isEmpty } && (isSettled() || goods.all { it.count >= it.maxStackSize })
    }

    /** 已经有一会儿没有新货送来。 */
    private fun isSettled() = (level?.gameTime ?: 0L) - goodsChanged >= INTERVAL


    private fun stock(wrap: Wrap) = inventory.getItem(wrapSlot(wrap)).count
    private fun use(packing: Packing) = packing.used.forEach { (wrap, count) -> inventory.removeItem(wrapSlot(wrap), count) }

    private fun ship(shipping: MailShipping, npc: String, mails: List<PackedMail>,
                     allocate: (PackedMail) -> List<ItemStack> = { shipping.allocate(npc, it) }) {
        shipping.send(npc, mails, allocate)
        shipping.level.playSound(null, blockPos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.35f, 1.5f)
    }

    /** 这一格能不能放这种东西，手动放入和机器送入都适用。 */
    fun fits(slot: Int, stack: ItemStack): Boolean = fits(slot, stack, upgraded)

    /** 机器送入 [stack] 时这一格最多收多少。散装货物只收任务还要的数量，所以不会被用不上的东西堵住。 */
    fun accepts(slot: Int, stack: ItemStack): Int {
        if (stack.isEmpty || !ContactConfig.mailAutomation.get()) return 0
        return ContactCompat.call(ContactCompat.Feature.AUTOMATION, 0) {
            when {
                !fits(slot, stack) || slot in GOODS && slot != goodsSlot(stack) -> 0
                slot in GOODS -> minOf(room(slot, stack), wanted(stack))
                slot == PARCEL -> if (inventory.getItem(slot).isEmpty) 1 else 0
                slot in WRAPS -> room(slot, stack)
                else -> 0
            }
        }
    }

    private fun room(slot: Int, stack: ItemStack): Int {
        val held = inventory.getItem(slot)
        return if (held.isEmpty || ItemStack.isSameItemSameComponents(held, stack)) stack.maxStackSize - held.count else 0
    }

    /** 每种货物同一时刻只往一格里放。机器会逐格试放再相加，几格都答应会让它以为能放进更多。同一种最多占一个包裹的格数，免得别的货放不进来。 */
    private fun goodsSlot(stack: ItemStack): Int {
        val open = GOODS.filter { fits(it, stack) && room(it, stack) > 0 }
        open.firstOrNull { !inventory.getItem(it).isEmpty }?.let { return it }
        val used = GOODS.count { ItemStack.isSameItemSameComponents(inventory.getItem(it), stack) }
        return if (used < LOOSE) open.firstOrNull() ?: -1 else -1
    }

    private fun wanted(stack: ItemStack): Int {
        val level = level as? ServerLevel ?: return 0
        // 包装材料先进材料格；放满后，收件人要的正好是它时才当作货物。
        Wrap.of(stack)?.let { if (stock(it) < stack.maxStackSize) return 0 }
        val shipping = shipping(level, findTeam() ?: return 0) ?: return 0
        val goods = GOODS.map(inventory::getItem).filter { !it.isEmpty } + stack
        if (upgraded) return plan(shipping).assign(goods, strategy, lastTask).sumOf { s -> s.parts.sumOf { if (it.index == goods.lastIndex) it.count else 0 } }
        val npc = DataManager.findNpc(level, recipient) ?: return 0
        if (problem(recipient, npc) != null) return 0
        return DataManager.demand(shipping.sender, shipping.data, ItemStack.EMPTY, goods, npc).counts.last()
    }

    override fun saveAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.saveAdditional(tag, registries)
        tag.putString("Recipient", recipient)
        tag.putString("Strategy", strategy.name)
        tag.putBoolean("OnlyComplete", onlyComplete)
        tag.putLong("LastTask", lastTask)
        tag.putBoolean("Powered", powered)
        tag.putBoolean("Push", push)
    }

    override fun loadAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.loadAdditional(tag, registries)
        recipient = tag.getString("Recipient")
        strategy = DispatchStrategy.entries.find { it.name == tag.getString("Strategy") } ?: DispatchStrategy.BOOK
        onlyComplete = tag.getBoolean("OnlyComplete")
        lastTask = tag.getLong("LastTask")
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

        fun isUpgraded(container: Container) = container.getItem(UPGRADE).`is`(ModMachines.DISPATCH_UPGRADE.get())

        /** 这一格能不能放这种东西，两端都用同一套规则。 */
        fun fits(slot: Int, stack: ItemStack, upgraded: Boolean): Boolean = when (slot) {
            PARCEL -> AddressedParcel.read(stack) != null
            in WRAPS -> Wrap.of(stack)?.let(::wrapSlot) == slot
            UPGRADE -> stack.`is`(ModMachines.DISPATCH_UPGRADE.get())
            else -> (slot < LOOSE || upgraded) && !AddressedParcel.isMail(stack)
        }
    }
}
