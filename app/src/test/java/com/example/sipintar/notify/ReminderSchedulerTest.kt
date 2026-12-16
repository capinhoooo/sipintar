package com.example.sipintar.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderSchedulerTest {
    private val wib = ZoneId.of("Asia/Jakarta")
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 11, 18, h, m, 0, 0, wib)

    @Test
    fun delayUntilLaterToday() = assertEquals(Duration.ofHours(9), ReminderScheduler.delayUntil(at(10), 19))

    @Test
    fun delayRollsToTomorrow() = assertEquals(Duration.ofHours(23).plusMinutes(30), ReminderScheduler.delayUntil(at(19, 30), 19))

    @Test
    fun delayAtExactHourIsTomorrow() = assertEquals(Duration.ofHours(24), ReminderScheduler.delayUntil(at(19), 19))

    @Test
    fun shownKeysSkipDuplicates() {
        var stored = emptyList<String>()
        val keys = ShownKeys(load = { stored }, store = { stored = it })
        assertFalse(keys.isShown("streak:u1:2026-11-18"))
        keys.markShown("streak:u1:2026-11-18")
        keys.markShown("streak:u1:2026-11-18")
        assertTrue(keys.isShown("streak:u1:2026-11-18"))
        assertEquals(1, stored.size)
    }

    @Test
    fun shownKeysKeepLatestFifty() {
        var stored = emptyList<String>()
        val keys = ShownKeys(load = { stored }, store = { stored = it })
        repeat(60) { keys.markShown("k$it") }
        assertEquals(50, stored.size)
        assertFalse(keys.isShown("k0"))
        assertTrue(keys.isShown("k59"))
    }

    @Test
    fun nextHourPrefersServerValue() = assertEquals(7, ReminderWorker.nextHour(fresh = 7, saved = 19))

    @Test
    fun nextHourFallsBackWhenServerUnreachable() = assertEquals(19, ReminderWorker.nextHour(fresh = null, saved = 19))
}
