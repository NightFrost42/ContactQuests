package com.creeperyang.contactquests.bridge;

import com.creeperyang.contactquests.quest.QuestRules;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.TeamData;

import java.util.List;
import java.util.Map;

/**
 * FTB Quests 任务对象的 Mixin 扩展接口，补充前置 Tag、互斥任务与按存档覆盖的本地化文本。
 */
public interface IQuestExtension {
    /** 返回本任务的标签与互斥条件，可直接修改。 */
    QuestRules contactQuests$getRules();

    /** 返回解锁本任务所需的全部 Tag 名称列表。 */
    default List<String> contactQuests$getRequiredTags() { return contactQuests$getRules().requiredTags; }

    /** 返回配置为互斥关系的关联任务显示标题列表。 */
    List<String> contactQuests$getMutexTasks();

    /** 判断指定队伍是否尚未满足所需 Tag 条件（返回 true 表示当前被 Tag 条件拦截）。 */
    default boolean contactQuests$areTagsMet(TeamData data) { return contactQuests$getRules().lacksTags(data); }

    /** 判断指定队伍是否已触发与本任务互斥的解锁/完成条件。 */
    boolean contactQuests$isLockedByMutex(TeamData data);

    /** 按语言保存的存档级标题、副标题与描述。 */
    Map<String, String> contactQuests$getTitleOverrides();

    Map<String, String> contactQuests$getSubtitleOverrides();

    Map<String, List<String>> contactQuests$getDescriptionOverrides();

    /** 设置或清除指定语言下的任务描述存档级覆盖文本；传 null 表示移除覆盖。 */
    default void contactQuests$setDescriptionOverride(String locale, List<String> description) {
        if (description == null) contactQuests$getDescriptionOverrides().remove(locale);
        else contactQuests$getDescriptionOverrides().put(locale, description);
    }

    /** 设置或清除指定语言下的任务标题存档级覆盖文本；传 null 表示移除覆盖。 */
    default void contactQuests$setTitleOverride(String locale, String title) {
        if (title == null) contactQuests$getTitleOverrides().remove(locale);
        else contactQuests$getTitleOverrides().put(locale, title);
        ((QuestObjectBase) this).clearCachedData();
    }

    /** 设置或清除指定语言下的任务副标题存档级覆盖文本；传 null 表示移除覆盖。 */
    default void contactQuests$setSubtitleOverride(String locale, String subtitle) {
        if (subtitle == null) contactQuests$getSubtitleOverrides().remove(locale);
        else contactQuests$getSubtitleOverrides().put(locale, subtitle);
    }

    /** 直接更新任务原生的描述，绕过按存档覆写的内容。 */
    default void contactQuests$setNativeDescription(List<String> description) {}
}
