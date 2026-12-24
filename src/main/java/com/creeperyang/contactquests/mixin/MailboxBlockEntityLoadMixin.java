package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.client.renderer.MailboxGlobalRenderer;
import com.creeperyang.contactquests.mailbox.TeamMailboxBinding;
import com.flechazo.contact.common.tileentity.MailboxBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/** 跟随邮箱的加载与卸载更新队伍标记。这些方法由本模组添加；Contact 以后自带同名方法时，只跳过这一组。 */
@Mixin(MailboxBlockEntity.class)
public abstract class MailboxBlockEntityLoadMixin extends BlockEntity {
    protected MailboxBlockEntityLoadMixin(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level != null && this.level.isClientSide) {
            MailboxGlobalRenderer.INSTANCE.track((MailboxBlockEntity) (Object) this);
        } else if (this.level instanceof ServerLevel serverLevel) {
            // 队伍可能在区块未加载期间被解散，延迟 1 tick 等团队数据就绪后重新校对归属标记。
            serverLevel.getServer().tell(new TickTask(serverLevel.getServer().getTickCount() + 1,
                    () -> TeamMailboxBinding.refresh(serverLevel, this.worldPosition)));
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (this.level != null && this.level.isClientSide) {
            MailboxGlobalRenderer.INSTANCE.untrack((MailboxBlockEntity) (Object) this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (this.level != null && this.level.isClientSide) {
            MailboxGlobalRenderer.INSTANCE.untrack((MailboxBlockEntity) (Object) this);
        }
    }
}
