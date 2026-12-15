package com.zeusvault.core.crypto

import kotlin.math.min

/** Rejects 0000, 1234, repeated or sequential digits and the user's birth year. */
object PinPolicy {
    fun problem(pin: String, birthYear: Int? = null): String? {
        if (!pin.all { it.isDigit() }) return "Use digits only"
        if (pin.length != 4 && pin.length != 6) return "Use 4 or 6 digits"
        if (pin.toSet().size == 1) return "Avoid repeats like ${pin.first().toString().repeat(pin.length)}"
        val d = pin.map { it - '0' }
        val steps = d.zipWithNext { a, b -> b - a }
        if (steps.all { it == 1 } || steps.all { it == -1 }) return "Avoid sequences like 1234"
        if (pin.length == 4 && pin.substring(0, 2) == pin.substring(2)) return "Avoid repeats like 1212"
        if (pin.length == 6 && (pin.substring(0, 3) == pin.substring(3) || pin.substring(0, 2).repeat(3) == pin)) return "Avoid repeated patterns"
        if (birthYear != null && pin.contains(birthYear.toString())) return "Avoid your birth year"
        return null
    }
}

/**
 * Failed attempts: after 5 wrong PINs a 30-second wait that doubles with each further miss,
 * up to 1 hour. Pure logic; the counter is persisted by [AttemptStore].
 */
object AttemptPolicy {
    const val FREE_ATTEMPTS = 5
    const val WIPE_AFTER = 15

    fun lockoutMillis(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0
        val doublings = failures - FREE_ATTEMPTS
        return min(30_000L shl min(doublings, 20), 3_600_000L)
    }
}

interface AttemptStore {
    var failures: Int
    var lockedUntil: Long
}

class AttemptLimiter(private val store: AttemptStore, private val clock: () -> Long = System::currentTimeMillis) {
    fun remainingLockMillis(): Long = (store.lockedUntil - clock()).coerceAtLeast(0)
    val failures get() = store.failures

    /** Returns true when the vault should be wiped (only if the user turned that on). */
    fun recordFailure(wipeEnabled: Boolean): Boolean {
        store.failures += 1
        store.lockedUntil = clock() + AttemptPolicy.lockoutMillis(store.failures)
        return wipeEnabled && store.failures >= AttemptPolicy.WIPE_AFTER
    }

    fun recordSuccess() {
        store.failures = 0
        store.lockedUntil = 0
    }
}
