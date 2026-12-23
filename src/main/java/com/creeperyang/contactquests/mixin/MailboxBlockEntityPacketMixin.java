package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IMailboxTeamAccessor;
import com.creeperyang.contactquests.client.renderer.MailboxGlobalRenderer;
import com.flechazo.contact.common.tileentity.MailboxBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

import java.util.UUID;

/** 队伍标记改变时立即同步给客户端。这些方法由本模组添加；Contact 以后自带同名方法时，只跳过这一组。 */
@Mixin(MailboxBlockEntity.class)
public abstract class MailboxBlockEntityPacketMixin extends BlockEntity {
    protected MailboxBlockEntityPacketMixin(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(@NotNull Connection net, @NotNull ClientboundBlockEntityDataPacket pkt, HolderLookup.@NotNull Provider lookupProvider) {
        super.onDataPacket(net, pkt, lookupProvider);
        // 标记被清除后更新包可能是空的，父类不会读取，因此这里要自己写回。
        CompoundTag tag = pkt.getTag();
        UUID team = tag.hasUUID(IMailboxTeamAccessor.TEAM_ID_NBT_KEY) ? tag.getUUID(IMailboxTeamAccessor.TEAM_ID_NBT_KEY) : null;
        if ((Object) this instanceof IMailboxTeamAccessor accessor) accessor.contactQuests$setTeamId(team);
        if (team != null && this.level != null && this.level.isClientSide) {
            MailboxGlobalRenderer.INSTANCE.track((MailboxBlockEntity) (Object) this);
        }
    }
}
