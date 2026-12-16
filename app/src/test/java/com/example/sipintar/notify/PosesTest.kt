package com.example.sipintar.notify

import com.example.sipintar.R
import org.junit.Assert.assertEquals
import org.junit.Test

class PosesTest {
    @Test
    fun eachReminderKindHasItsPose() {
        assertEquals(R.drawable.pintar_sleep, Poses.forKind("streak"))
        assertEquals(R.drawable.pintar_think, Poses.forKind("streak_repair"))
        assertEquals(R.drawable.pintar_happy, Poses.forKind("vacation_end"))
        assertEquals(R.drawable.pintar_hero, Poses.forKind("weekly"))
        assertEquals(R.drawable.pintar_think, Poses.forKind("rank_drop"))
        assertEquals(R.drawable.pintar_face, Poses.forKind("something_new"))
    }

    @Test
    fun quizPoseFollowsScore() {
        assertEquals(R.drawable.pintar_happy, Poses.forScore(80))
        assertEquals(R.drawable.pintar_hero, Poses.forScore(60))
        assertEquals(R.drawable.pintar_think, Poses.forScore(59))
    }
}
