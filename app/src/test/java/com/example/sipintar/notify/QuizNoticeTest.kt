package com.example.sipintar.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class QuizNoticeTest {
    private val today = LocalDate.of(2026, 12, 7)

    @Test
    fun postsWhenEnabledAndNotOnVacation() = assertTrue(QuizNotice.shouldPost(true, null, null, today))

    @Test
    fun skipsWhenDisabled() = assertFalse(QuizNotice.shouldPost(false, null, null, today))

    @Test
    fun skipsDuringVacationLikeTheEmail() = assertFalse(QuizNotice.shouldPost(true, "2026-12-06", "2026-12-08", today))

    @Test
    fun postsAfterVacationEnded() = assertTrue(QuizNotice.shouldPost(true, "2026-12-01", "2026-12-06", today))

    @Test
    fun copyMatchesEmailSubject() {
        val (title, body) = QuizNotice.copy("Pemrograman", score = 80, correct = 8, total = 10, xp = 45)
        assertEquals("Hasil kuis Pemrograman: nilai 80", title)
        assertEquals("8 dari 10 benar, +45 XP. Pembahasan lengkap ada di Riwayat.", body)
    }
}
