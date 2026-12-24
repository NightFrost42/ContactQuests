package com.creeperyang.contactquests.mixin;

import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 暴露 FTB 任务文件根对象的刷新索引表方法，供脚本图谱修改后重建查找索引。 */
@Mixin(BaseQuestFile.class)
public interface QuestFileAccessor {
    @Invoker(value = "refreshIDMap", remap = false)
    void contactQuests$refreshIdMap();

    @Accessor(value = "questObjectMap", remap = false)
    Long2ObjectOpenHashMap<QuestObjectBase> contactQuests$objects();
}
