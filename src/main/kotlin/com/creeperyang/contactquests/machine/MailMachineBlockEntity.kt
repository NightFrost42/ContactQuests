package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.data.RewardDistributionManager
import dev.ftb.mods.ftbteams.api.Team
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.Container
import net.minecraft.world.ContainerHelper
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import java.util.UUID
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.world.Containers
import net.minecraft.world.MenuProvider
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu

/** 绑定了队伍的收寄设备：谁的邮件由绑定决定，不靠猜测旁边的机器是谁放的。 */
abstract class MailMachineBlockEntity(type: BlockEntityType<*>, pos: BlockPos, state: BlockState, size: Int) : BlockEntity(type, pos, state) {
    val inventory: SimpleContainer = object : SimpleContainer(size) {
        override fun setChanged() {
            super.setChanged()
            inventoryChanged()
        }
        override fun stillValid(player: Player) = Container.stillValidBlockEntity(this@MailMachineBlockEntity, player)
    }

    /** 为 null 时还没有绑定。 */
    var team: UUID? = null
        private set
    /** 放下它的玩家；方块预先绑定过时，是绑定它的队员。 */
    protected var placer: UUID? = null
        private set

    /** 做一次该做的事，并说明结果。 */
    protected abstract fun work(level: ServerLevel, team: Team): MachineStatus
    abstract fun serverTick(level: ServerLevel)

    protected open fun inventoryChanged() = setChanged()

    /** 上一次做事时的情况。 */
    var status: MachineStatus? = null
        private set

    open fun run(level: ServerLevel): MachineStatus = when {
        !ContactConfig.mailAutomation.get() -> MachineStatus(MachineState.DISABLED)
        team == null -> MachineStatus(MachineState.UNBOUND)
        else -> findTeam()?.let { found ->
            ContactCompat.call(ContactCompat.Feature.AUTOMATION, MachineStatus(MachineState.UNAVAILABLE)) { work(level, found) }
        } ?: MachineStatus(MachineState.NO_TEAM)
    }.also { status = it }

    /** 比较器读到的强度。 */
    open fun comparatorSignal(): Int = AbstractContainerMenu.getRedstoneSignalFromContainer(inventory)

    /** 队员亲手拆的时刻，只在那一 tick 有效。 */
    private var broken = -1L

    /** 有人正在拆它。只有队员亲手拆，里面的东西才掉在地上。 */
    fun brokenBy(level: ServerLevel, player: Player) {
        val team = findTeam()
        if (MachineTeams.realPlayer(player) != null && (team == null || player.uuid in team.members)) broken = level.gameTime
    }

    /** 方块没了，处理里面的东西。不是队员亲手拆的，寄回队伍邮箱，免得被人拆开捡走。 */
    fun emptyOut(level: ServerLevel) {
        if (inventory.isEmpty) return
        val team = findTeam()
        if (team == null || broken == level.gameTime) return Containers.dropContents(level, blockPos, inventory)
        val receiver = placer?.takeIf { it in team.members } ?: team.owner
        inventory.removeAllItems().forEach { RewardDistributionManager.distributeTo(receiver, team.id, it, team.name.string, false, true) }
        RewardDistributionManager.flush(level.server.overworld())
        val message = Component.translatable("contactquests.machine.returned", blockState.block.name).withStyle(ChatFormatting.GOLD)
        team.onlineMembers.forEach { it.sendSystemMessage(message) }
    }

    /** 有人打开界面或看着它时显示的内容。 */
    open fun view(level: ServerLevel): MachineView {
        val now = status ?: run(level)
        return MachineView(listOf(now.text()) + now.notes, now.quest)
    }

    fun findTeam(): Team? {
        val found = MachineTeams.find(team ?: return null, placer)
        if (found != null && found.id != team) bind(found.id, placer)
        return found
    }

    fun bind(id: UUID?, by: UUID?) {
        team = id
        placer = by
        setChanged()
    }

    /** 预先绑定过并且还算数的按物品上的队伍，谁来放都一样；否则归放置者的队伍。[player] 为 null 时不是真人放的。 */
    internal fun placed(player: ServerPlayer?, binding: MachineTeams.Binding?) {
        val bound = binding?.let(MachineTeams::find)
        if (bound != null) return bind(bound.id, binding.by)
        val own = player?.let(MachineTeams::of)
        bind(own?.id, player?.uuid)
        // 物品上写着别的队伍，说明一下现在归谁。
        if (binding != null && own != null) player.say(Component.translatable("contactquests.machine.bound", own.name).withStyle(ChatFormatting.GREEN))
    }

    /** 从来没有绑定过的谁都能认领。绑定失效后只有原来绑定的人和现在的队友可以，和个人邮箱一样不会被路人拿走。 */
    private fun isClaimable(own: Team) = placer?.let { MachineTeams.of(it)?.id == own.id } ?: (team == null)

    /** 右键打开；没有绑定或绑定已经失效时，绑定到点它的人所在的队伍。 */
    fun use(player: ServerPlayer) {
        val current = findTeam()
        val own = MachineTeams.of(player)
        when {
            current != null && player.uuid !in current.members ->
                player.say(Component.translatable("contactquests.machine.other_team", current.name).withStyle(ChatFormatting.RED))
            current != null -> open(player, current)
            own == null -> player.say(Component.translatable("message.contactquests.binding.no_team").withStyle(ChatFormatting.RED))
            !isClaimable(own) -> player.say(Component.translatable("contactquests.machine.not_yours").withStyle(ChatFormatting.RED))
            else -> {
                bind(own.id, player.uuid)
                player.say(Component.translatable("contactquests.machine.bound", own.name).withStyle(ChatFormatting.GREEN))
            }
        }
    }

    private fun open(player: ServerPlayer, team: Team) {
        val name = team.name
        player.openMenu(object : MenuProvider {
            override fun getDisplayName(): Component = blockState.block.name
            override fun createMenu(id: Int, inventory: Inventory, opener: Player): AbstractContainerMenu = createMenu(id, inventory, player, name)
        }) { buffer ->
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, name)
            writeMenu(buffer, player)
        }
    }

    protected abstract fun createMenu(id: Int, inventory: Inventory, player: ServerPlayer, team: Component): AbstractContainerMenu
    protected open fun writeMenu(buffer: RegistryFriendlyByteBuf, player: ServerPlayer) {}

    private fun ServerPlayer.say(message: Component) = displayClientMessage(message, true)

    /** 旁边已加载的方块，按固定顺序。 */
    protected fun neighbors(level: ServerLevel): Sequence<Pair<BlockPos, BlockState>> = Direction.entries.asSequence()
        .map { blockPos.relative(it) }.filter(level::isLoaded).map { it to level.getBlockState(it) }

    override fun saveAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.saveAdditional(tag, registries)
        team?.let { tag.putUUID("Team", it) }
        placer?.let { tag.putUUID("Placer", it) }
        ContainerHelper.saveAllItems(tag, inventory.items, registries)
    }

    override fun loadAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.loadAdditional(tag, registries)
        team = if (tag.hasUUID("Team")) tag.getUUID("Team") else null
        placer = if (tag.hasUUID("Placer")) tag.getUUID("Placer") else null
        inventory.items.clear()
        ContainerHelper.loadAllItems(tag, inventory.items, registries)
    }
}
