package com.example.sipintar.notify

import java.time.LocalDate

/** When and what the quiz result notification says; mirrors the backend quiz result email. */
object QuizNotice {
    fun shouldPost(enabled: Boolean, vacationStart: String?, vacationEnd: String?, today: LocalDate): Boolean {
        if (!enabled) return false
        if (vacationStart == null || vacationEnd == null) return true
        return today.isBefore(LocalDate.parse(vacationStart)) || today.isAfter(LocalDate.parse(vacationEnd))
    }

    fun copy(topic: String, score: Int, correct: Int, total: Int, xp: Int): Pair<String, String> =
        "Hasil kuis $topic: nilai $score" to "$correct dari $total benar, +$xp XP. Pembahasan lengkap ada di Riwayat."
}
