package com.shieldchild.app.engine

import com.shieldchild.app.data.AccessState
import com.shieldchild.app.data.AppLimit
import com.shieldchild.app.data.PreferencesRepository
import java.util.Calendar

/**
 * How much screen time is left before a lock, for the child's notification, the 5/1-minute warnings
 * and the parent dashboard, so they all show the same number. Assumes the phone stays in use, the
 * way the limits count. null means nothing locks before midnight.
 */
object TimeLeft {

    private val engine = PolicyEngine()

    /**
     * Minutes until the whole phone locks: the daily limit, bedtime, or a grant or instant-lock pause
     * running out, whichever comes first. 0 when it is locked now. A parent session is ignored: it
     * only lasts minutes and the child's locks return after it.
     */
    fun phoneMinutes(repo: PreferencesRepository, usedMinutes: Long, cal: Calendar = Calendar.getInstance()): Long? {
        val policy = repo.getCurfewPolicy()
        val limitPausedUntil = repo.getLimitPausedUntil()
        val bedtimePausedUntil = repo.getBedtimePausedUntil()
        val instantPausedUntil = repo.getInstantPausedUntil()
        val at = cal.clone() as Calendar
        val day = at.get(Calendar.DAY_OF_YEAR)
        var minute = 0L
        // One step per minute until midnight: bedtime, pauses and the limit all run out on whole minutes.
        while (at.get(Calendar.DAY_OF_YEAR) == day) {
            val t = at.timeInMillis
            val access = AccessState(
                isBedtimePaused = t < bedtimePausedUntil,
                isLimitPaused = t < limitPausedUntil,
                isInstantPaused = t < instantPausedUntil
            )
            val reached = engine.isDailyLimitReached(policy, usedMinutes + minute)
            if (engine.evaluateDeviceLock(policy, reached, at, access) != null) return minute
            at.add(Calendar.MINUTE, 1)
            minute++
        }
        return null
    }

    /**
     * Minutes left on one app's own limit, not counting the phone's locks. 0 when it's used up or
     * blocked; null for essential apps, apps without a limit and apps given the rest of today.
     */
    fun appMinutes(repo: PreferencesRepository, limit: AppLimit, usedMinutes: Long, now: Long = System.currentTimeMillis()): Long? {
        if (limit.isEssential) return null
        if (limit.isBlocked) return 0L
        if (limit.dailyLimitMinutes <= 0) return null
        val left = (limit.dailyLimitMinutes - usedMinutes).coerceAtLeast(0L)
        val pausedUntil = maxOf(repo.getAppPausedUntil(limit.packageName), repo.getAppPausedUntil(AccessState.ALL_APPS))
        if (pausedUntil <= now) return left
        if (pausedUntil >= nextMidnight(now)) return null
        // Extra time doesn't stop the count, so once it ends only what was left of the limit remains.
        return maxOf((pausedUntil - now) / 60_000L, left)
    }

    private fun nextMidnight(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
