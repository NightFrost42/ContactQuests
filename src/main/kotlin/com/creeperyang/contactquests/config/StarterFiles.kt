package com.creeperyang.contactquests.config

import com.creeperyang.contactquests.order.OrderBoard
import com.creeperyang.contactquests.quest.QuestTemplates
import com.creeperyang.contactquests.quest.QuestValues
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import net.minecraftforge.fml.ModList
import net.minecraftforge.fml.loading.FMLPaths

/** 自带的任务样板、脚本类型声明和示例脚本。写到整合包目录供作者查看和修改，已经改过的文件不会覆盖。 */
internal object StarterFiles {
    class Result(val written: List<String>, val kept: List<String>)

    /** 类型声明和示例所在的文件夹，和它们在资源里的位置一致。游戏不会执行这里的脚本，要复制到 `server_scripts` 才生效。 */
    const val SCRIPTS = "kubejs/contactquests"
    val examples = listOf("adventurer_guild", "daily_orders", "random_commissions", "story_branch", "faction_reputation", "dynamic_trader", "ai_npc_commission")

    /** 记下每个文件写出时的内容，更新模组后才能分清哪些是作者改过的。 */
    private val record: Path get() = FMLPaths.CONFIGDIR.get().resolve("contactquests/.starter_files.json")

    private fun files(): Map<Path, String> = QuestTemplates.bundled.associate { QuestTemplates.folder.resolve("$it.json") to QuestTemplates.bundled(it) } +
        (OrderBoard.folder.resolve("daily_orders.json") to orders()) +
        if (ModList.get().isLoaded("kubejs")) (listOf("contactquests.d.ts") + examples.map { "$it.js" }).associate { FMLPaths.GAMEDIR.get().resolve(SCRIPTS).resolve(it) to script(it) }
        else emptyMap()

    fun script(name: String): String = read("$SCRIPTS/$name")

    /** 轮换订单的示例，写出时没有启用。 */
    fun orders(): String = read("orders/daily_orders.json")

    private fun read(name: String): String = StarterFiles::class.java.getResourceAsStream("/contactquests/$name")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun write(): Result {
        val root = FMLPaths.GAMEDIR.get()
        val known = runCatching { (QuestValues.read(Files.readString(record)) as Map<*, *>).entries.associateTo(sortedMapOf()) { "${it.key}" to "${it.value}" } }
            .getOrDefault(sortedMapOf<String, String>())
        val written = mutableListOf<String>()
        val kept = mutableListOf<String>()
        files().forEach { (path, text) ->
            val name = root.relativize(path).joinToString("/")
            val old = if (Files.isRegularFile(path)) hash(Files.readAllBytes(path)) else null
            val new = hash(text.toByteArray())
            if (old != null && old != new && old != known[name]) {
                kept += name
                return@forEach
            }
            if (old != new) {
                Files.createDirectories(path.parent)
                ConfigFiles.replace(path, text.toByteArray())
                written += name
            }
            known[name] = new
        }
        ConfigFiles.replace(record, QuestValues.write(known).toByteArray())
        return Result(written, kept)
    }

    private fun hash(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
}
