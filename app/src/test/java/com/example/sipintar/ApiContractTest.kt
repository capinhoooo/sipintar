package com.example.sipintar

import com.example.sipintar.data.model.AttemptDetail
import com.example.sipintar.data.model.AuthStartResponse
import com.example.sipintar.data.model.AuthVerifyResponse
import com.example.sipintar.data.model.ChatDetail
import com.example.sipintar.data.model.Conversation
import com.example.sipintar.data.model.CreateChatRequest
import com.example.sipintar.data.model.CreateQuizRequest
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.Exam
import com.example.sipintar.data.model.ExamIntensity
import com.example.sipintar.data.model.ExamPatch
import com.example.sipintar.data.model.Explanation
import com.example.sipintar.data.model.GradeResponse
import com.example.sipintar.data.model.Lecture
import com.example.sipintar.data.model.QuizSource
import com.example.sipintar.data.model.ReviewCard
import com.example.sipintar.data.model.ReviewSummary
import com.example.sipintar.data.model.SaveCardsResponse
import com.example.sipintar.data.model.SendMessageRequest
import com.example.sipintar.data.model.StreakRepair
import com.example.sipintar.data.model.StudySource
import com.example.sipintar.data.model.VisionExtract
import com.example.sipintar.data.model.Leaderboard
import com.example.sipintar.data.model.NotificationList
import com.example.sipintar.data.model.RankView
import com.example.sipintar.data.model.Reward
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.Quiz
import com.example.sipintar.data.model.QuizAttempt
import com.example.sipintar.data.model.SendMessageResponse
import com.example.sipintar.data.model.SubmitQuizRequest
import com.example.sipintar.data.model.SubmitQuizResponse
import com.example.sipintar.data.model.Topic
import com.example.sipintar.data.model.User
import com.example.sipintar.data.model.UserPatch
import com.example.sipintar.data.remote.SiJson
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Decodes real backend responses (captured live or serialized by the backend's own schemas) with the app's models. */
class ApiContractTest {
    private fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("fixtures/$name.json")) { "missing fixture $name" }.readText()

    private inline fun <reified T> decode(name: String): T = SiJson.decodeFromString(fixture(name))

    @Test fun auth() {
        assertEquals(600, decode<AuthStartResponse>("auth_start").expiresIn)
        val verify = decode<AuthVerifyResponse>("auth_verify")
        assertEquals("Rina", verify.user.name)
        assertTrue(verify.user.notifyStreak)
    }

    @Test fun userAndPatch() {
        assertEquals(30, decode<User>("me").dailyGoalXp)
        val patched = decode<User>("me_patch")
        assertEquals(20, patched.dailyGoalXp)
        assertEquals(21, patched.reminderHour)
    }

    @Test fun patchEncodesOnlyChangedFieldsInSnakeCase() {
        assertEquals("""{"daily_goal_xp":20}""", SiJson.encodeToString(UserPatch(dailyGoalXp = 20)))
        assertEquals("""{"answers":[2,-1]}""", SiJson.encodeToString(SubmitQuizRequest(listOf(2, -1))))
    }

    @Test fun progress() {
        val p = decode<Progress>("progress")
        assertEquals(1, p.level)
        assertEquals(7, p.week.size)
        assertEquals(3, p.quests.size)
        assertEquals(10, p.badges.size)
        assertTrue(p.badges.all { it.earnedAt == null })
        assertEquals(6, p.topicsProgress.size)
        assertFalse(p.streakRepairAvailable)
        assertTrue(decode<Progress>("progress_repair").streakRepairAvailable)
    }

    @Test fun topicsAndLeaderboard() {
        assertEquals(6, decode<List<Topic>>("topics").size)
        val board = decode<Leaderboard>("leaderboard")
        assertTrue(board.entries.isEmpty())
        assertNull(board.me?.rank)
    }

    @Test fun chats() {
        val created = decode<Conversation>("chat_create")
        assertEquals("basis-data", created.topicId)
        assertEquals(created.id, decode<List<Conversation>>("chats").single().id)
        assertTrue(decode<ChatDetail>("chat_detail").messages.isEmpty())
        val sent = decode<SendMessageResponse>("send_message")
        assertEquals("assistant", sent.assistantMessage.role)
        assertTrue(sent.reward.streakExtended)
        assertEquals("first_question", sent.reward.newBadges.single().id)
        assertTrue(sent.reward.questsCompleted.single().done)
    }

    @Test fun quiz() {
        val quiz = decode<Quiz>("quiz")
        assertEquals(Difficulty.Hard, Difficulty.from(quiz.difficulty))
        assertEquals(4, quiz.questions.single().options.size)
        assertEquals(2, quiz.questions.single().answerIndex)
        val submit = decode<SubmitQuizResponse>("submit")
        assertEquals(100, submit.attempt.score)
        assertFalse(submit.reward.leveledUp)
        assertEquals(listOf(2), decode<AttemptDetail>("attempt_detail").answers)
        assertTrue(decode<List<QuizAttempt>>("attempts").isEmpty())
    }

    @Test fun oldPayloadsDefaultNewFields() {
        val me = decode<User>("me")
        assertNull(me.vacationEnd)
        assertEquals("normal", decode<Conversation>("chat_create").mode)
        assertNull(decode<Quiz>("quiz").questions.single().concept)
        assertFalse(decode<SubmitQuizResponse>("submit").reward.streakRepaired)
    }

    @Test fun vacationAndLeaderboard() {
        val me = decode<User>("me_vacation")
        assertEquals("2026-11-27", me.vacationEnd)
        assertEquals(1, me.vacationUsesLeft)
        assertTrue(decode<Leaderboard>("leaderboard_vacation").entries.single { it.isMe }.onVacation)
    }

    @Test fun tutorChat() {
        val chat = decode<Conversation>("chat_tutor")
        assertEquals("tutor", chat.mode)
        assertEquals(1, chat.hintLevel)
        assertEquals(
            """{"topic_id":"basis-data","mode":"tutor","seed":"Soal"}""",
            SiJson.encodeToString(CreateChatRequest("basis-data", "tutor", "Soal")),
        )
        assertEquals("""{"topic_id":"basis-data"}""", SiJson.encodeToString(CreateChatRequest("basis-data")))
        assertEquals(
            """{"content":"","mode":"normal","intent":"hint"}""",
            SiJson.encodeToString(SendMessageRequest("", "normal", "hint")),
        )
        val hint = decode<SendMessageResponse>("send_message_hint")
        assertEquals(1, hint.hintLevel)
        assertEquals("Minta petunjuk", hint.userMessage.content)
        assertEquals(0, decode<SendMessageResponse>("send_message").hintLevel)
    }

    @Test fun quizConceptsAndRepair() {
        val quiz = decode<Quiz>("quiz_concept")
        assertEquals("2NF", quiz.questions[0].concept)
        assertNull(quiz.questions[1].concept)
        assertTrue(decode<SubmitQuizResponse>("submit_repaired").reward.streakRepaired)
        assertTrue(decode<Explanation>("explain").tip.isNotBlank())
    }

    @Test fun quizSourceEncodesTypeDiscriminator() {
        fun enc(src: QuizSource) = SiJson.encodeToString(CreateQuizRequest("basis-data", "medium", 10, source = src))
        assertEquals(
            """{"topic_id":"basis-data","difficulty":"medium","count":10,"source":{"type":"pdf","id":"s1","page_from":1,"page_to":12,"concepts":["2NF"]}}""",
            enc(QuizSource.Pdf("s1", 1, 12, listOf("2NF"))),
        )
        assertTrue(enc(QuizSource.Text("abc")).endsWith(""""source":{"type":"text","text":"abc"}}"""))
        assertTrue(enc(QuizSource.Lecture("l1")).endsWith(""""source":{"type":"lecture","id":"l1"}}"""))
        assertEquals("""{"topic_id":"t","difficulty":"easy","count":5}""", SiJson.encodeToString(CreateQuizRequest("t", "easy", 5)))
    }

    @Test fun review() {
        val summary = decode<ReviewSummary>("review_summary")
        assertEquals(7, summary.dueToday)
        assertEquals(7, summary.forecast.size)
        val due = decode<List<ReviewCard>>("review_due")
        assertEquals(listOf("1NF", "2NF", "3NF", "BCNF"), due[0].options)
        assertEquals(8, due[0].preview.easy)
        assertNull(due[1].answerIndex)
        val graded = decode<GradeResponse>("review_grade")
        assertEquals(4, graded.intervalDays)
        assertEquals(graded.nextDue, graded.card.dueDate)
        assertEquals(5, decode<SaveCardsResponse>("review_cards_add").added)
    }

    @Test fun sources() {
        assertEquals("Normalisasi", decode<VisionExtract>("vision_extract").subject)
        val pdf = decode<StudySource>("source_pdf")
        assertEquals(12, pdf.pages)
        assertEquals(4, pdf.concepts.size)
        assertEquals("2026-11-22T08:00:00Z", pdf.expiresAt)
    }

    @Test fun streakRepair() {
        val offer = decode<StreakRepair>("streak_repair")
        assertTrue(offer.available)
        assertEquals(14, offer.lostStreak)
        assertFalse(offer.repaired)
        val none = decode<StreakRepair>("streak_repair_none")
        assertFalse(none.available)
        assertTrue(none.repaired)
    }

    @Test fun lectureAndExam() {
        val lecture = decode<Lecture>("lecture")
        assertEquals(3, lecture.summary.size)
        assertEquals(1120, lecture.marked.single().atSec)
        assertNull(lecture.transcript)
        val detail = decode<Lecture>("lecture_detail")
        assertTrue(detail.savedToReview)
        assertEquals(2, detail.flashcardItems.size)
        assertNull(detail.flashcardItems[1].concept)
        val exam = decode<Exam>("exam")
        assertEquals(ExamIntensity.Normal, ExamIntensity.from(exam.intensity))
        assertEquals("focus", exam.concepts[1].status)
        assertEquals(97, exam.projected?.ngebut)
        assertEquals("Indexing", exam.planToday?.quizConcept)
        assertEquals("""{"exam_date":"2026-12-03"}""", SiJson.encodeToString(ExamPatch(examDate = "2026-12-03")))
    }

    @Test
    fun notificationsDecode() {
        val items = decode<NotificationList>("notifications").items
        assertEquals(listOf("streak_repair", "weekly"), items.map { it.kind })
        assertEquals("sipintar://streak-repair", items[0].deepLink)
        assertNull(items[1].deepLink)
    }

    @Test
    fun rankDecodes() {
        val r = decode<RankView>("rank")
        assertEquals("Mahir", r.overall.tier)
        assertEquals(1, r.topics[0].daysUntilDrop)
        assertFalse(r.topics[1].rated)
        assertNull(r.topics[1].tier)
        assertEquals(listOf(30, 125, 220, null, null, null, null), r.race.thisWeek)
        assertTrue(r.race.freezeAwarded)
    }

    @Test
    fun rewardCarriesRankUpAndRaceFreeze() {
        val w = decode<Reward>("reward_rank")
        assertEquals("Basis Data", w.rankUp?.topicName)
        assertTrue(w.rankUp!!.firstRating)
        assertTrue(w.raceFreezeAwarded)
    }
}
