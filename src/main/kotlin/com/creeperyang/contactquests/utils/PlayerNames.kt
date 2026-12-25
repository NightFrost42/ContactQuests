package com.creeperyang.contactquests.utils

import net.minecraft.server.MinecraftServer
import net.neoforged.neoforge.common.UsernameCache
import java.util.UUID

/** 来过这个服务器的玩家名字。只查在线列表和本地缓存，不联网。 */
internal object PlayerNames {
    fun all(server: MinecraftServer): Set<String> =
        (server.playerList.players.map { it.scoreboardName } + UsernameCache.getMap().values).toSet()

    /** 没有见过时返回 UUID 的前几位。 */
    fun of(server: MinecraftServer, id: UUID): String =
        server.playerList.getPlayer(id)?.scoreboardName ?: UsernameCache.getLastKnownUsername(id) ?: id.toString().take(8)

    fun find(server: MinecraftServer, name: String): UUID? = server.playerList.getPlayerByName(name)?.uuid
        ?: UsernameCache.getMap().entries.firstOrNull { it.value.equals(name, ignoreCase = true) }?.key
}
