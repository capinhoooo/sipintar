package com.example.sipintar.ui.chat

import com.example.sipintar.data.model.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatItemsTest {
    private var n = 0
    private fun msg(role: String, content: String) = Message("m${n++}", role, content, "2026-11-21T09:00:00Z")

    @Test fun hintRequestsFoldIntoNumberedHintBubbles() {
        val items = chatItems(
            listOf(
                msg("user", "Bagaimana membalik linked list?"),
                msg("assistant", "Apa yang harus berubah?"),
                msg("user", "Minta petunjuk"),
                msg("assistant", "Pakai tiga pointer."),
                msg("user", "Minta petunjuk"),
                msg("assistant", "Simpan next dulu."),
                msg("user", "Tunjukkan jawaban"),
                msg("assistant", "Ini jawabannya."),
            ),
        )
        assertEquals(5, items.size)
        assertEquals(listOf(1, 2), items.filterIsInstance<ChatItem.Hint>().map { it.number })
        assertTrue(items.last() is ChatItem.Plain)
        assertTrue(items.none { it is ChatItem.Plain && it.message.content == "Minta petunjuk" })
    }

    @Test fun typedAnswerRestartsHintNumbering() {
        val items = chatItems(
            listOf(
                msg("user", "Soal"),
                msg("user", "Minta petunjuk"),
                msg("assistant", "Petunjuk A"),
                msg("user", "Jawabanku X"),
                msg("assistant", "Hampir."),
                msg("user", "Minta petunjuk"),
                msg("assistant", "Petunjuk B"),
            ),
        )
        assertEquals(listOf(1, 1), items.filterIsInstance<ChatItem.Hint>().map { it.number })
    }
}
