package com.creeperyang.contactquests.config

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

internal object ConfigFiles {
    /** JSON 写错时，真正的原因和行号在内层异常里。 */
    fun reason(error: Exception): String = error.cause?.message ?: error.message ?: error.toString()

    /** 先写临时文件再替换，进程中途退出也不会留下半截配置。 */
    fun replace(path: Path, bytes: ByteArray) {
        val temp = Files.createTempFile(path.parent, path.fileName.toString(), ".tmp")
        try {
            Files.write(temp, bytes)
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
