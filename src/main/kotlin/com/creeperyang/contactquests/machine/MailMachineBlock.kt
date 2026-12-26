package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.registry.ModMachines
import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.ItemInteractionResult
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.BaseEntityBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult

/** 取件台和寄件台共用的方块行为。物品接口挂在它们自己身上，Contact 的邮箱和邮筒不受影响。 */
abstract class MailMachineBlock(properties: Properties) : BaseEntityBlock(properties) {
    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING)
    }

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, context.horizontalDirection.opposite)

    override fun rotate(state: BlockState, rotation: Rotation): BlockState = state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
    override fun mirror(state: BlockState, mirror: Mirror): BlockState = state.rotate(mirror.getRotation(state.getValue(FACING)))
    override fun getRenderShape(state: BlockState): RenderShape = RenderShape.MODEL

    override fun <T : BlockEntity> getTicker(level: Level, state: BlockState, type: BlockEntityType<T>): BlockEntityTicker<T>? =
        if (level.isClientSide) null else BlockEntityTicker { world, _, _, entity ->
            if (world is ServerLevel) (entity as? MailMachineBlockEntity)?.serverTick(world)
        }

    override fun setPlacedBy(level: Level, pos: BlockPos, state: BlockState, placer: LivingEntity?, stack: ItemStack) {
        super.setPlacedBy(level, pos, state, placer, stack)
        if (!level.isClientSide) (level.getBlockEntity(pos) as? MailMachineBlockEntity)?.placed(MachineTeams.realPlayer(placer), MachineTeams.read(stack))
    }

    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hit: BlockHitResult): InteractionResult {
        if (player is ServerPlayer) (level.getBlockEntity(pos) as? MailMachineBlockEntity)?.use(player)
        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    override fun playerWillDestroy(level: Level, pos: BlockPos, state: BlockState, player: Player): BlockState {
        if (level is ServerLevel) (level.getBlockEntity(pos) as? MailMachineBlockEntity)?.brokenBy(level, player)
        return super.playerWillDestroy(level, pos, state, player)
    }

    /** 掉落的方块不带绑定，见战利品表。整体搬动时方块实体已先取走，不会走到这里。 */
    override fun onRemove(state: BlockState, level: Level, pos: BlockPos, replacement: BlockState, moved: Boolean) {
        if (!state.`is`(replacement.block)) {
            (level.getBlockEntity(pos) as? MailMachineBlockEntity)?.let {
                if (level is ServerLevel) it.emptyOut(level)
                level.updateNeighbourForOutputSignal(pos, this)
            }
        }
        super.onRemove(state, level, pos, replacement, moved)
    }

    override fun hasAnalogOutputSignal(state: BlockState): Boolean = true
    override fun getAnalogOutputSignal(state: BlockState, level: Level, pos: BlockPos): Int =
        (level.getBlockEntity(pos) as? MailMachineBlockEntity)?.comparatorSignal() ?: 0

    companion object {
        val FACING = BlockStateProperties.HORIZONTAL_FACING
    }
}

class MailDispatcherBlock(properties: Properties) : MailMachineBlock(properties) {
    override fun codec(): MapCodec<MailDispatcherBlock> = CODEC
    override fun newBlockEntity(pos: BlockPos, state: BlockState) = MailDispatcherBlockEntity(pos, state)

    /** 手持派件升级右键直接装上。 */
    override fun useItemOn(stack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): ItemInteractionResult {
        if (!stack.`is`(ModMachines.DISPATCH_UPGRADE.get())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
        val installed = player !is ServerPlayer || (level.getBlockEntity(pos) as? MailDispatcherBlockEntity)?.install(player, stack) == true
        return if (installed) ItemInteractionResult.sidedSuccess(level.isClientSide) else ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
    }

    override fun neighborChanged(state: BlockState, level: Level, pos: BlockPos, neighbor: Block, neighborPos: BlockPos, moved: Boolean) {
        if (!level.isClientSide) (level.getBlockEntity(pos) as? MailDispatcherBlockEntity)?.signal(level.hasNeighborSignal(pos))
        super.neighborChanged(state, level, pos, neighbor, neighborPos, moved)
    }

    private companion object {
        val CODEC: MapCodec<MailDispatcherBlock> = simpleCodec(::MailDispatcherBlock)
    }
}

class MailCollectorBlock(properties: Properties) : MailMachineBlock(properties) {
    override fun codec(): MapCodec<MailCollectorBlock> = CODEC
    override fun newBlockEntity(pos: BlockPos, state: BlockState) = MailCollectorBlockEntity(pos, state)

    private companion object {
        val CODEC: MapCodec<MailCollectorBlock> = simpleCodec(::MailCollectorBlock)
    }
}
