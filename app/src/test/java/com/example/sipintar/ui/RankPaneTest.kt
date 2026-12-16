package com.example.sipintar.ui

import com.example.sipintar.data.model.TopicRank
import com.example.sipintar.ui.leaderboard.caption
import com.example.sipintar.ui.leaderboard.meter
import com.example.sipintar.ui.leaderboard.sortForAttention
import org.junit.Assert.assertEquals
import org.junit.Test

class RankPaneTest {
    private fun rated(id: String, tier: String, score: Int, drop: Int?, toNext: Int?, next: String? = "Master") =
        TopicRank(id, rated = true, score = score, tier = tier, answers = 12, daysUntilDrop = drop, nextTier = next, pointsToNext = toNext)

    @Test
    fun droppingTopicsComeFirstThenClosestToNextTier() {
        val list = listOf(
            TopicRank("a", rated = false, answers = 4),
            rated("b", "Mahir", 70, drop = 9, toNext = 10),
            rated("c", "Ahli", 81, drop = 1, toNext = 9),
            rated("d", "Cakap", 58, drop = 12, toNext = 2),
        )
        assertEquals(listOf("c", "d", "b", "a"), sortForAttention(list).map { it.topicId })
    }

    @Test
    fun captions() {
        assertEquals("4/10 soal untuk mendapat pangkat", caption(TopicRank("a", rated = false, answers = 4)))
        assertEquals("Turun ke Mahir besok. Satu kuis cukup untuk menahannya.", caption(rated("c", "Ahli", 80, drop = 1, toNext = 10)))
        assertEquals("2 poin lagi ke Mahir", caption(rated("d", "Cakap", 58, drop = 12, toNext = 2, next = "Mahir")))
    }

    @Test
    fun meterFillsWithinTier() {
        assertEquals(0.5f, meter(rated("b", "Mahir", 70, drop = 9, toNext = 10)), 0.001f)
        assertEquals(0.4f, meter(TopicRank("a", rated = false, answers = 4)), 0.001f)
    }
}
