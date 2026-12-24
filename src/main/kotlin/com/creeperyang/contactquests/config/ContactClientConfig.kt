package com.creeperyang.contactquests.config

import net.minecraftforge.common.ForgeConfigSpec


/** 只影响自己这台电脑的显示与提示，不需要和服务器一致。 */
object ContactClientConfig {
    private val BUILDER = ForgeConfigSpec.Builder()

    val SPEC: ForgeConfigSpec

    val fillRecipient: ForgeConfigSpec.BooleanValue
    val mailSound: ForgeConfigSpec.BooleanValue
    val mailboxIcon: ForgeConfigSpec.BooleanValue

    init {
        fillRecipient = BUILDER
            .comment("把任务信件放进邮筒时，自动填好收件人。填好后仍可以修改。")
            .comment("Fill in the recipient when you put quest mail into a postbox. You can still change it.")
            .define("fill_recipient", true)

        mailSound = BUILDER
            .comment("邮箱收到新邮件时，播放一声轻响。")
            .comment("Play a soft bell when new mail reaches your mailbox.")
            .define("mail_sound", true)

        mailboxIcon = BUILDER
            .comment("手持绑定卡或看向自己队伍的邮箱时，在邮箱上方显示图标。")
            .comment("Show an icon above your team's mailbox while you hold a binding card or look at the mailbox.")
            .define("mailbox_icon", true)

        SPEC = BUILDER.build()
    }
}
