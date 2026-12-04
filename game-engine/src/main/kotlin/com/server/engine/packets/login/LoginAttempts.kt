package com.server.engine.packets.login

/**
 * Failed logins per account name. An account is locked for [lockMillis] after [limit] failures,
 * and failures are forgotten that long after the latest one. Game thread only.
 */
class LoginAttempts(
    private val limit: Int = 3,
    private val lockMillis: Long = 5 * 60_000L,
    private val capacity: Int = 1024,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 }
) {

    private class Failures(var count: Int = 0, var latest: Long = 0)

    private val failures = LinkedHashMap<String, Failures>()

    fun isLocked(name: String): Boolean {
        val entry = failures[key(name)] ?: return false
        if (isExpired(entry)) {
            failures.remove(key(name))
            return false
        }
        return entry.count >= limit
    }

    fun failed(name: String) {
        val key = key(name)
        val entry = failures.remove(key)?.takeUnless(::isExpired) ?: Failures()
        if (failures.size >= capacity) makeRoom()
        entry.count++
        entry.latest = now()
        failures[key] = entry
    }

    fun succeeded(name: String) {
        failures.remove(key(name))
    }

    private fun makeRoom() {
        failures.values.removeIf(::isExpired)
        if (failures.size >= capacity) {
            // Fewest failures goes first, so that spraying made-up names does not unlock a real one.
            failures.entries.minByOrNull { it.value.count }?.let { failures.remove(it.key) }
        }
    }

    private fun isExpired(entry: Failures) = now() - entry.latest >= lockMillis

    private fun key(name: String) = name.lowercase()

}
