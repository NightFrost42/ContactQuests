package com.creeperyang.contactquests.data

import java.util.PriorityQueue
import java.util.UUID

/** One logical tick per overworld update. Only remaining ticks cross the save boundary.
 * The insertion list also preserves FIFO ties across restarts and reentrant callbacks. */
internal class DeliveryQueue<T>(
    private val team: (T) -> UUID?,
    private val owner: (T) -> UUID
) {
    class Ticket<T>(val mail: T, val sequence: Long, var due: Long)

    private var clock = 0L
    private var sequence = 0L
    private val due = PriorityQueue(compareBy<Ticket<T>> { it.due }.thenBy { it.sequence })
    private val parked = hashMapOf<Pair<UUID, UUID?>, ArrayDeque<Ticket<T>>>()
    private val waiting = ArrayDeque<Pair<UUID, UUID?>>()
    private val entries = linkedSetOf<Ticket<T>>()
    private val players = hashMapOf<Pair<UUID, UUID?>, LinkedHashSet<Ticket<T>>>()
    private fun key(mail: T) = owner(mail) to team(mail)

    fun add(mail: T, ticks: Int): Ticket<T> {
        val ticket = Ticket(mail, sequence++, clock + ticks.coerceAtLeast(0))
        entries.add(ticket)
        players.getOrPut(key(mail)) { linkedSetOf() }.add(ticket)
        due.add(ticket)
        return ticket
    }

    fun deadline(delay: Int) = clock + delay
    fun until(deadline: Long) = (deadline - clock).coerceAtLeast(0).toInt()
    fun remaining(ticket: Ticket<T>) = until(ticket.due)
    fun all(): Sequence<Ticket<T>> = entries.asSequence()
    fun pending(): Sequence<Pair<T, Int>> = all().map { it.mail to remaining(it) }
    fun forPlayer(player: UUID, teamId: UUID?) = players[player to teamId].orEmpty()

    fun records(player: UUID, teamId: UUID?, map: (Ticket<T>) -> MailRecord): MailSource {
        val tickets = forPlayer(player, teamId)
        return MailSource(tickets.size) { skip, count ->
            tickets.asSequence().drop(skip).take(count).map(map).toList()
        }
    }

    // Park all offline mail without repeatedly touching every letter. Wake in bounded batches.
    fun wake(ready: (UUID, UUID?) -> Boolean) {
        if (parked.isEmpty()) return
        var budget = 128
        // Round-robin over identities so offline senders cannot monopolise an update.
        repeat(minOf(128, parked.size)) {
            val identity = waiting.removeFirst()
            val tickets = parked.getValue(identity)
            if (ready(identity.first, identity.second)) {
                while (tickets.isNotEmpty() && budget > 0) {
                    due.add(tickets.removeFirst())
                    budget--
                }
            }
            if (tickets.isEmpty()) parked.remove(identity) else waiting.addLast(identity)
            if (budget == 0) return
        }
    }

    /** A positive result reschedules a retry, zero parks until wake, null completes. */
    fun tick(deliver: (Ticket<T>) -> Int?): Boolean {
        if (due.isEmpty()) return false
        clock++
        val cutoff = sequence
        // 单条回调可能触发昂贵的脚本或发奖。至少处理一条，超时后保留原截止时间和 FIFO 顺序。
        val started = System.nanoTime()
        repeat(128) { processed ->
            if (processed > 0 && System.nanoTime() - started >= 6_000_000L) return true
            val ticket = due.peek() ?: return true
            if (ticket.due > clock || ticket.sequence >= cutoff) return true
            due.remove()
            val retry = try {
                deliver(ticket)
            } catch (failure: Throwable) {
                due.add(ticket)
                throw failure
            }
            if (retry == null) {
                entries.remove(ticket)
                val id = key(ticket.mail)
                if (players.getValue(id).apply { remove(ticket) }.isEmpty()) players.remove(id)
            } else if (retry == 0) {
                val identity = key(ticket.mail)
                parked.getOrPut(identity) {
                    waiting.addLast(identity)
                    ArrayDeque()
                }.addLast(ticket)
            } else {
                ticket.due = clock + retry
                due.add(ticket)
            }
        }
        return true
    }
}
