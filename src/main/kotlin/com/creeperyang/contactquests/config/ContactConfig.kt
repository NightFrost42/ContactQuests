package com.creeperyang.contactquests.config

import com.electronwill.nightconfig.core.CommentedConfig
import com.electronwill.nightconfig.core.file.CommentedFileConfig
import com.electronwill.nightconfig.core.file.FileNotFoundAction
import com.electronwill.nightconfig.core.io.ParsingException
import com.electronwill.nightconfig.core.io.ParsingMode
import com.electronwill.nightconfig.toml.TomlFormat
import net.minecraftforge.common.ForgeConfigSpec
import net.minecraftforge.fml.config.ConfigTracker

/**
 * 一次保存几项设置。Forge 的 set 每次都写盘，另一个线程又会把文件读回同一份内存，
 * 两边撞上会丢掉刚改的值，甚至读取出错。所以先把新文件整份换上，再让 Forge 加锁读回来。
 */
fun ForgeConfigSpec.saveAll(changes: Map<ForgeConfigSpec.ConfigValue<*>, Any>) {
    val loaded = ConfigTracker.INSTANCE.fileMap().values.first { it.getSpec<ForgeConfigSpec>() === this }.configData as CommentedFileConfig
    val toml = TomlFormat.instance()
    val updated = CommentedConfig.of({ LinkedHashMap() }, toml)
    try {
        toml.createParser().parse(loaded.nioPath, updated, ParsingMode.REPLACE, FileNotFoundAction.READ_NOTHING)
    } catch (_: ParsingException) {
        // 文件被手工写坏时，留下读到的部分，其余由 correct 补上默认值。
    }
    changes.forEach { (option, value) -> updated.set<Any>(option.path, value) }
    correct(updated)
    ConfigFiles.replace(loaded.nioPath, toml.createWriter().writeToString(updated).toByteArray())
    loaded.load()
    afterReload()
}

object ContactConfig {
    private val BUILDER = ForgeConfigSpec.Builder()

    val SPEC: ForgeConfigSpec

    val enableDeliveryTime: ForgeConfigSpec.BooleanValue

    val autoFillSpeed: ForgeConfigSpec.IntValue

    val mailHistoryLimit: ForgeConfigSpec.IntValue

    val retryInterval: ForgeConfigSpec.IntValue

    val defaultTargetAddressee: ForgeConfigSpec.ConfigValue<String>

    val mailAutomation: ForgeConfigSpec.BooleanValue

    val automationNeedsWrapping: ForgeConfigSpec.BooleanValue

    init {
        BUILDER.comment("Contact Quests General Configuration").push("general")

        enableDeliveryTime = BUILDER
            .comment("是否启用物流延迟功能 (Enable parcel delivery delay)")
            .comment("如果设置为 false，所有包裹将立即送达。")
            .define("enable_delivery_time", true)

        autoFillSpeed = BUILDER
            .comment("自动填充明信片的打字速度 (Auto-fill typing speed)")
            .comment("单位：Tick (1 tick = 0.05秒)")
            .comment("0 = 立即填充 (关闭打字机效果 / Instant fill)")
            .comment("1 = 极快 (Very Fast), 2 = 正常 (Normal), >2 = 慢速 (Slow)")
            .defineInRange("auto_fill_speed", 1, 0, 100)

        mailHistoryLimit = BUILDER
            .comment("Recent completed deliveries per player. Set to 0 to disable and clear history.")
            .defineInRange("mail_history_limit", 100, 0, 100)

        retryInterval = BUILDER
            .comment("邮箱已满或发送失败时的重试检测间隔 (Retry interval when mailbox is full)")
            .comment("单位：Tick")
            .defineInRange("retry_interval", 10, 1, 12000)

        defaultTargetAddressee = BUILDER
            .comment("新创建的任务和奖励默认的收件人 (Default target addressee for new rewards)")
            .comment("这将作为默认值填入，你可以随时在任务编辑器中修改它。")
            .define("default_target_addressee", "QuestNPC")

        mailAutomation = BUILDER
            .comment("是否允许取件台和寄件台工作 (Allow the Mail Collector and Mail Dispatcher to work)")
            .comment("关闭后方块和里面的物品都保留，只是不再收寄。(When off, they keep their items but stop working.)")
            .define("mail_automation", true)

        automationNeedsWrapping = BUILDER
            .comment("寄件台打包散装货物和机械动力包裹时，是否像手动寄件一样消耗信封或包装纸")
            .comment("(Whether the Mail Dispatcher uses up envelopes or wrapping paper, as mailing by hand does)")
            .define("automation_needs_wrapping", true)

        BUILDER.pop()

        SPEC = BUILDER.build()
    }
}