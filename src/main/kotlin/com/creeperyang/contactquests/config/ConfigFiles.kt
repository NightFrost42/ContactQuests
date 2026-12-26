package com.creeperyang.contactquests.config

import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

internal object ConfigFiles {
    /** JSON 写错时，真正的原因和行号在内层异常里。 */
    fun reason(error: Exception): String = error.cause?.message ?: error.message ?: error.toString()

    /** 先写临时文件再替换，进程中途退出也不会留下半截配置。 */
    fun replace(path: Path, bytes: ByteArray) = replace(path, bytes, ATTEMPTS)

    /** 自动同步可以在下一刻重试，文件被占用时立即把控制权交回主线程。 */
    fun replaceOnce(path: Path, bytes: ByteArray) = replace(path, bytes, 1)

    private fun replace(path: Path, bytes: ByteArray, attempts: Int) {
        val temp = Files.createTempFile(path.parent, path.fileName.toString(), ".tmp")
        try {
            Files.write(temp, bytes)
            for (attempt in 1..attempts) {
                try {
                    return move(temp, path)
                } catch (busy: AccessDeniedException) {
                    // Windows 上，杀毒软件和编辑器会短暂占用刚写过的文件，稍等就好。
                    if (attempt == attempts) throw busy
                    Thread.sleep(20)
                }
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private const val ATTEMPTS = 10

    private fun move(temp: Path, path: Path) {
        try {
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
