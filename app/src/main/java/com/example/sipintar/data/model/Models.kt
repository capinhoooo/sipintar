package com.example.sipintar.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Mirrors docs/API.md. JSON is snake_case; the Json instance applies SnakeCase naming.

@Serializable
data class User(
    val id: String,
    val name: String,
    val email: String,
    val timezone: String,
    val dailyGoalXp: Int,
    val reminderHour: Int,
    val notifyStreak: Boolean,
    val notifyQuizResult: Boolean,
    val notifyWeekly: Boolean,
    val createdAt: String,
    val vacationStart: String? = null,
    val vacationEnd: String? = null,
    val vacationUsesLeft: Int = 0,
)

@Serializable
data class UserPatch(
    val name: String? = null,
    val dailyGoalXp: Int? = null,
    val reminderHour: Int? = null,
    val timezone: String? = null,
    val notifyStreak: Boolean? = null,
    val notifyQuizResult: Boolean? = null,
    val notifyWeekly: Boolean? = null,
)

@Serializable
data class AuthStartRequest(val name: String, val email: String, val timezone: String)

@Serializable
data class AuthStartResponse(val status: String, val expiresIn: Int)

@Serializable
data class AuthVerifyRequest(val email: String, val code: String)

@Serializable
data class AuthVerifyResponse(val token: String, val user: User)

@Serializable
data class Topic(val id: String, val name: String, val description: String, val emoji: String)

@Serializable
data class DayXp(val date: String, val xp: Int)

@Serializable
data class Quest(val id: String, val title: String, val progress: Int, val target: Int, val done: Boolean)

@Serializable
data class Badge(
    val id: String,
    val title: String,
    val description: String,
    val emoji: String,
    val earnedAt: String? = null,
)

@Serializable
data class TopicProgress(
    val topicId: String,
    val quizzesDone: Int = 0,
    val bestScore: Int? = null,
    val questionsAsked: Int = 0,
)

@Serializable
data class Progress(
    val xpTotal: Int,
    val level: Int,
    val levelXp: Int,
    val levelXpNeeded: Int,
    val streakCurrent: Int,
    val streakLongest: Int,
    val streakFreezes: Int,
    val streakExtendedToday: Boolean,
    val todayXp: Int,
    val dailyGoalXp: Int,
    val week: List<DayXp> = emptyList(),
    val quests: List<Quest> = emptyList(),
    val badges: List<Badge> = emptyList(),
    val topicsProgress: List<TopicProgress> = emptyList(),
    val streakRepairAvailable: Boolean = false,
)

@Serializable
data class Reward(
    val xpAwarded: Int,
    val streakCurrent: Int,
    val streakExtended: Boolean,
    val level: Int,
    val leveledUp: Boolean,
    val newBadges: List<Badge> = emptyList(),
    val questsCompleted: List<Quest> = emptyList(),
    val streakRepaired: Boolean = false,
    val rankUp: RankUp? = null,
    val raceFreezeAwarded: Boolean = false,
)

/** A topic reached a tier it never held before. */
@Serializable
data class RankUp(val topicId: String, val topicName: String, val tier: String, val firstRating: Boolean)

@Serializable
data class LeaderboardEntry(
    val rank: Int,
    val name: String,
    val xp: Int,
    val isMe: Boolean = false,
    val onVacation: Boolean = false,
)

@Serializable
data class LeaderboardMe(val rank: Int? = null, val xp: Int = 0)

@Serializable
data class Leaderboard(
    val weekStart: String,
    val entries: List<LeaderboardEntry> = emptyList(),
    val me: LeaderboardMe? = null,
)

@Serializable
data class Conversation(
    val id: String,
    val topicId: String,
    val title: String = "",
    val lastMessage: String? = null,
    val updatedAt: String,
    val messageCount: Int = 0,
    val mode: String = ConversationMode.Normal.wire,
    val hintLevel: Int = 0,
)

@Serializable
data class Message(val id: String, val role: String, val content: String, val createdAt: String)

@Serializable
data class ChatDetail(val conversation: Conversation, val messages: List<Message>)

@Serializable
data class CreateChatRequest(val topicId: String, val mode: String? = null, val seed: String? = null)

@Serializable
data class UpdateChatRequest(val mode: String)

@Serializable
data class SendMessageRequest(val content: String, val mode: String, val intent: String? = null)

@Serializable
data class SendMessageResponse(val userMessage: Message, val assistantMessage: Message, val reward: Reward, val hintLevel: Int = 0)

@Serializable
data class Question(
    val index: Int,
    val question: String,
    val options: List<String>,
    val answerIndex: Int,
    val explanation: String,
    val concept: String? = null,
)

@Serializable
data class Quiz(
    val id: String,
    val topicId: String,
    val difficulty: String,
    val questionCount: Int,
    val questions: List<Question>,
    val createdAt: String,
)

@Serializable
data class CreateQuizRequest(
    val topicId: String,
    val difficulty: String,
    val count: Int,
    val focus: String? = null,
    val source: QuizSource? = null,
)

/** Grounding text for quiz generation; encoded with a "type" discriminator. */
@Serializable
sealed interface QuizSource {
    @Serializable @SerialName("pdf")
    data class Pdf(val id: String, val pageFrom: Int, val pageTo: Int, val concepts: List<String>? = null) : QuizSource

    @Serializable @SerialName("text")
    data class Text(val text: String) : QuizSource

    @Serializable @SerialName("lecture")
    data class Lecture(val id: String) : QuizSource
}

@Serializable
data class SubmitQuizRequest(val answers: List<Int>)

@Serializable
data class QuizAttempt(
    val id: String,
    val quizId: String,
    val topicId: String,
    val difficulty: String,
    val correct: Int,
    val total: Int,
    val score: Int,
    val createdAt: String,
)

@Serializable
data class SubmitQuizResponse(val attempt: QuizAttempt, val reward: Reward)

@Serializable
data class AttemptDetail(val attempt: QuizAttempt, val quiz: Quiz, val answers: List<Int>)

enum class Difficulty(val wire: String, val label: String, val hint: String) {
    Easy("easy", "Mudah", "Konsep dasar dan definisi"),
    Medium("medium", "Sedang", "Penerapan dan analisis"),
    Hard("hard", "Sulit", "Kasus kompleks, XP ganda"),
    ;

    companion object {
        fun from(wire: String) = entries.firstOrNull { it.wire == wire } ?: Medium
    }
}

enum class ChatMode(val wire: String) { Normal("normal"), Simpler("simpler"), Example("example") }

enum class ConversationMode(val wire: String) { Normal("normal"), Tutor("tutor") }

enum class TutorIntent(val wire: String) { Hint("hint"), Reveal("reveal") }

@Serializable
data class ExplainRequest(val questionIndex: Int, val chosenIndex: Int)

@Serializable
data class Explanation(val whyWrong: String, val whyRight: String, val tip: String)

// Spaced repetition

enum class ReviewGrade(val wire: String) { Again("again"), Hard("hard"), Good("good"), Easy("easy") }

@Serializable
data class ReviewForecastDay(val date: String, val count: Int)

@Serializable
data class ReviewTopicSummary(val topicId: String, val due: Int, val total: Int)

@Serializable
data class ReviewSummary(
    val dueToday: Int,
    val total: Int,
    val forecast: List<ReviewForecastDay> = emptyList(),
    val topics: List<ReviewTopicSummary> = emptyList(),
)

/** Interval in days each grade would schedule. */
@Serializable
data class GradePreview(val again: Int, val hard: Int, val good: Int, val easy: Int)

@Serializable
data class ReviewCard(
    val id: String,
    val topicId: String,
    val concept: String? = null,
    val source: String,
    val front: String,
    val back: String,
    val options: List<String>? = null,
    val answerIndex: Int? = null,
    val intervalDays: Int = 0,
    val reps: Int = 0,
    val dueDate: String,
    val preview: GradePreview,
)

@Serializable
data class GradeRequest(val grade: String)

@Serializable
data class GradeResponse(val card: ReviewCard, val nextDue: String, val intervalDays: Int, val reward: Reward)

@Serializable
data class SaveCardsRequest(val source: String, val sourceRef: String)

@Serializable
data class SaveCardsResponse(val added: Int)

// Photo and PDF sources

@Serializable
data class VisionExtract(val text: String, val topicId: String, val subject: String? = null)

@Serializable
data class StudySource(
    val id: String,
    val filename: String,
    val pages: Int,
    val concepts: List<String> = emptyList(),
    val expiresAt: String? = null,
)

// Streak repair

@Serializable
data class StreakRepair(
    val available: Boolean,
    val lostStreak: Int? = null,
    val quizzesDone: Int = 0,
    val quizzesNeeded: Int = 2,
    val expiresAt: String? = null,
    val repaired: Boolean = false,
)

// Lectures

@Serializable
data class LectureSummaryItem(val term: String, val desc: String)

@Serializable
data class LectureMark(val atSec: Int, val text: String)

@Serializable
data class LectureFlashcard(val front: String, val back: String, val concept: String? = null)

/** List and create responses omit [transcript] and [flashcardItems]; GET /lectures/{id} includes them. */
@Serializable
data class Lecture(
    val id: String,
    val topicId: String,
    val title: String,
    val durationSec: Int,
    val summary: List<LectureSummaryItem> = emptyList(),
    val keyTerms: List<String> = emptyList(),
    val marked: List<LectureMark> = emptyList(),
    val flashcards: Int = 0,
    val savedToReview: Boolean = false,
    val createdAt: String,
    val transcript: String? = null,
    val flashcardItems: List<LectureFlashcard> = emptyList(),
)

// Exams

enum class ExamIntensity(val wire: String, val label: String) {
    Santai("santai", "Santai"),
    Normal("normal", "Normal"),
    Ngebut("ngebut", "Ngebut"),
    ;

    companion object {
        fun from(wire: String) = entries.firstOrNull { it.wire == wire } ?: Normal
    }
}

@Serializable
data class ExamConcept(val concept: String, val mastery: Int, val status: String)

@Serializable
data class ExamProjection(val santai: Int, val normal: Int, val ngebut: Int)

@Serializable
data class ExamPlan(val cards: Int, val minutes: Int, val quizConcept: String? = null)

@Serializable
data class Exam(
    val id: String,
    val topicId: String,
    val title: String,
    val examDate: String,
    val daysLeft: Int,
    val intensity: String,
    val mastery: Int = 0,
    val concepts: List<ExamConcept> = emptyList(),
    val projected: ExamProjection? = null,
    val planToday: ExamPlan? = null,
)

@Serializable
data class ExamRequest(val topicId: String, val title: String, val examDate: String, val intensity: String)

@Serializable
data class ExamPatch(
    val title: String? = null,
    val examDate: String? = null,
    val intensity: String? = null,
)

@Serializable
data class VacationRequest(val days: Int)

/** A reminder from `GET /me/notifications`, shown as a phone notification at the reminder hour. */
@Serializable
data class PhoneNotification(
    val key: String,
    val kind: String,
    val title: String,
    val body: String,
    val deepLink: String? = null,
)

@Serializable
data class NotificationList(val items: List<PhoneNotification>)

/** `GET /me/rank`: personal mastery rank per topic and overall, plus the this-week-vs-last-week race. */
@Serializable
data class RankView(val overall: OverallRank, val topics: List<TopicRank>, val race: Race)

@Serializable
data class OverallRank(val score: Int? = null, val tier: String? = null, val ratedTopics: Int = 0)

@Serializable
data class TopicRank(
    val topicId: String,
    val rated: Boolean,
    val score: Int? = null,
    val tier: String? = null,
    val answers: Int = 0,
    val answersNeeded: Int = 10,
    val idleDays: Int? = null,
    val daysUntilDrop: Int? = null,
    val nextTier: String? = null,
    val pointsToNext: Int? = null,
    val focus: List<String> = emptyList(),
)

@Serializable
data class Race(
    val thisWeek: List<Int?>,
    val lastWeek: List<Int>,
    val hasOpponent: Boolean,
    val beatLastWeek: Boolean,
    val freezeAwarded: Boolean,
)
