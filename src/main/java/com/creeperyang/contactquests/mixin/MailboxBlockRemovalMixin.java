package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.compat.contact.ContactCompat;
import com.creeperyang.contactquests.mailbox.TeamMailboxBinding;
import com.flechazo.contact.common.block.DoubleHorizontalBlock;
import com.flechazo.contact.common.block.MailboxBlock;
import com.flechazo.contact.platform.PlatformHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/** 邮箱以任何方式消失时清理归属。这个方法由本模组添加；Contact 以后自带同名方法时，只跳过这一项。 */
@Mixin(MailboxBlock.class)
public abstract class MailboxBlockRemovalMixin extends DoubleHorizontalBlock {
    protected MailboxBlockRemovalMixin(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        if (!level.isClientSide && state.getBlock() != replacement.getBlock()) {
            BlockPos upper = TeamMailboxBinding.upperHalf(state, pos);
            // 原版 Contact 的 playerWillDestroy 无法捕获爆炸、支撑方块脱落或脚本替换导致的销毁；只要物理方块移除就需同步清理绑定数据与视觉标记。
            ContactCompat.attempt(ContactCompat.Feature.MAILBOX, null, () -> {
                PlatformHelper.removeMailboxData(GlobalPos.of(level.dimension(), upper));
                return null;
            });
            TeamMailboxBinding.INSTANCE.updateMarker(level, upper, null);
        }
        super.onRemove(state, level, pos, replacement, moved);
    }
}
