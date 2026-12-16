package com.example.sipintar.notify

import androidx.annotation.DrawableRes
import com.example.sipintar.R

/** Which 3D Pintar render goes with each message; mirrors the poses in the backend email templates. */
object Poses {
    @DrawableRes
    fun forKind(kind: String): Int = when (kind) {
        "streak" -> R.drawable.pintar_sleep
        "streak_repair", "rank_drop" -> R.drawable.pintar_think
        "vacation_end" -> R.drawable.pintar_happy
        "weekly" -> R.drawable.pintar_hero
        else -> R.drawable.pintar_face
    }

    @DrawableRes
    fun forScore(score: Int): Int = when {
        score >= 80 -> R.drawable.pintar_happy
        score >= 60 -> R.drawable.pintar_hero
        else -> R.drawable.pintar_think
    }
}
