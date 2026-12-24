package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.config.ConfigFiles
import dev.ftb.mods.ftbquests.quest.Chapter
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension
import net.minecraft.server.level.ServerLevel
import net.minecraftforge.fml.loading.FMLPaths

/** 任务定义文件：一个 JSON 里写一个或多个章节，格式和脚本里的 `b.chapter`、`b.quest` 相同。 */
internal object QuestFiles {
    val folder: Path get() = FMLPaths.CONFIGDIR.get().resolve("contactquests/quests")

    fun list(folder: Path): List<Path> = if (!Files.isDirectory(folder)) emptyList()
        else Files.list(folder).use { files -> files.filter { Files.isRegularFile(it) && it.extension == "json" }.sorted().toList() }

    fun names(): List<String> = list(folder).map { it.nameWithoutExtension }

    /** [name] 可以带 `.json`，但不能指到别的目录。 */
    fun resolve(folder: Path, name: String): Path {
        val plain = name.trim().removeSuffix(".json")
        require(plain.isNotEmpty() && plain.length <= 64 && plain.first() != '.' && plain.none { it in "\\/:*?\"<>|" || it.isISOControl() }) {
            "'$name' cannot be used as a file name"
        }
        return folder.resolve("$plain.json")
    }

    /** 写出 [chapters]。同名文件内容不同时，旧的改名为 `.json.bak`。 */
    fun save(level: ServerLevel, chapters: List<Chapter>, name: String): Pair<Path, QuestExport> {
        val path = resolve(folder, name)
        val file = QuestGraphService.editable(level)
        val export = QuestExport(level, file, chapters)
        val text = QuestValues.write(export.definition)
        Files.createDirectories(folder)
        if (Files.exists(path) && Files.readString(path) != text) {
            Files.move(path, path.resolveSibling("${path.fileName}.bak"), StandardCopyOption.REPLACE_EXISTING)
        }
        ConfigFiles.replace(path, text.toByteArray())
        return path to export
    }

    /** 读入一个文件。[checkOnly] 时只检查。 */
    fun load(level: ServerLevel, name: String, checkOnly: Boolean): QuestGraphBatch.Result {
        val document = read(Files.readString(resolve(folder, name)))
        return QuestGraphBatch.run(level, checkOnly) { it.load(document) }
    }

    fun read(text: String): Map<String, Any?> = map(QuestValues.read(text), "file")

    fun map(value: Any?, what: String): Map<String, Any?> = (value as? Map<*, *> ?: error("the $what must be an object: { ... }"))
        .entries.associateTo(linkedMapOf()) { it.key.toString() to it.value }

    fun maps(value: Any?, what: String): List<Map<String, Any?>> =
        (value as? Collection<*> ?: error("the file needs a list called \"$what\"")).map { map(it, "entry of \"$what\"") }
}
