package com.shieldchild.app.engine

import android.content.ContextWrapper
import com.shieldchild.app.data.AppLimit
import com.shieldchild.app.data.GrantMethod
import com.shieldchild.app.data.LockReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/** Default policy: 120 min/day, Sat/Sun unlimited, bedtime 21:00–07:00. */
class TimeLeftTest {

    private val repo = testRepo().also { it.getCurfewPolicy() } // starts today's counters
    private val context = ContextWrapper(null)

    // 2026-10-14 is a Wednesday, 2026-10-17 a Saturday.
    private fun at(day: Int, hour: Int, minute: Int = 0): Calendar =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.OCTOBER, day, hour, minute) }

    private val noon = at(14, 12)
    private val game = AppLimit("com.game", "Game", dailyLimitMinutes = 30)

    private fun noBedtime() = repo.saveCurfewPolicy(repo.getCurfewPolicy().copy(isCurfewScheduled = false))

    @Test
    fun phoneLeftIsTheLimitMinusUse() {
        assertEquals(20L, TimeLeft.phoneMinutes(repo, 100, noon))
        assertEquals(0L, TimeLeft.phoneMinutes(repo, 130, noon))
    }

    @Test
    fun bedtimeCutsTheLimitShort() {
        assertEquals(30L, TimeLeft.phoneMinutes(repo, 0, at(14, 20, 30)))
    }

    @Test
    fun unlimitedDayRunsToBedtimeOrMidnight() {
        assertEquals(9 * 60L, TimeLeft.phoneMinutes(repo, 500, at(17, 12)))
        noBedtime()
        assertNull(TimeLeft.phoneMinutes(repo, 500, at(17, 12)))
    }

    @Test
    fun extraMinutesShowWhileTheyLast() {
        AccessGrants.grantMinutes(context, repo, 15, LockReason.TOTAL_SCREEN_TIME_EXCEEDED, GrantMethod.PIN, noon.timeInMillis)
        assertEquals(15L, TimeLeft.phoneMinutes(repo, 130, noon))
        // With most of the limit still left, that's what counts once the 15 minutes end.
        assertEquals(60L, TimeLeft.phoneMinutes(repo, 60, noon))
    }

    @Test
    fun restOfTodayLeavesOnlyBedtime() {
        AccessGrants.grantRestOfToday(context, repo, LockReason.TOTAL_SCREEN_TIME_EXCEEDED, GrantMethod.PIN, noon)
        assertEquals(9 * 60L, TimeLeft.phoneMinutes(repo, 500, noon))
        noBedtime()
        assertNull(TimeLeft.phoneMinutes(repo, 500, noon))
        assertNull(TimeLeft.appMinutes(repo, game, 300, noon.timeInMillis))
    }

    @Test
    fun appLeft() {
        assertEquals(20L, TimeLeft.appMinutes(repo, game, 10, noon.timeInMillis))
        assertEquals(0L, TimeLeft.appMinutes(repo, game, 45, noon.timeInMillis))
        assertEquals(0L, TimeLeft.appMinutes(repo, game.copy(isBlocked = true), 0, noon.timeInMillis))
        assertNull(TimeLeft.appMinutes(repo, game.copy(isEssential = true), 0, noon.timeInMillis))
        AccessGrants.grantMinutes(context, repo, 15, LockReason.TOTAL_SCREEN_TIME_EXCEEDED, GrantMethod.PIN, noon.timeInMillis, game.packageName)
        assertEquals(15L, TimeLeft.appMinutes(repo, game, 45, noon.timeInMillis))
    }
}
