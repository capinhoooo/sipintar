package com.example.sipintar.data

import com.example.sipintar.data.local.SessionStore
import com.example.sipintar.data.model.AttemptDetail
import com.example.sipintar.data.model.AuthStartRequest
import com.example.sipintar.data.model.AuthVerifyRequest
import com.example.sipintar.data.model.ChatDetail
import com.example.sipintar.data.model.ChatMode
import com.example.sipintar.data.model.Conversation
import com.example.sipintar.data.model.ConversationMode
import com.example.sipintar.data.model.Exam
import com.example.sipintar.data.model.ExamIntensity
import com.example.sipintar.data.model.ExamPatch
import com.example.sipintar.data.model.ExamRequest
import com.example.sipintar.data.model.ExplainRequest
import com.example.sipintar.data.model.Explanation
import com.example.sipintar.data.model.GradeRequest
import com.example.sipintar.data.model.GradeResponse
import com.example.sipintar.data.model.Lecture
import com.example.sipintar.data.model.QuizSource
import com.example.sipintar.data.model.ReviewCard
import com.example.sipintar.data.model.ReviewGrade
import com.example.sipintar.data.model.ReviewSummary
import com.example.sipintar.data.model.SaveCardsRequest
import com.example.sipintar.data.model.StreakRepair
import com.example.sipintar.data.model.StudySource
import com.example.sipintar.data.model.TutorIntent
import com.example.sipintar.data.model.UpdateChatRequest
import com.example.sipintar.data.model.VacationRequest
import com.example.sipintar.data.model.VisionExtract
import com.example.sipintar.data.model.CreateChatRequest
import com.example.sipintar.data.model.CreateQuizRequest
import com.example.sipintar.data.model.Difficulty
import com.example.sipintar.data.model.Leaderboard
import com.example.sipintar.data.model.PhoneNotification
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.RankView
import com.example.sipintar.data.model.Quiz
import com.example.sipintar.data.model.QuizAttempt
import com.example.sipintar.data.model.SendMessageRequest
import com.example.sipintar.data.model.SendMessageResponse
import com.example.sipintar.data.model.SubmitQuizRequest
import com.example.sipintar.data.model.SubmitQuizResponse
import com.example.sipintar.data.model.Topic
import com.example.sipintar.data.model.User
import com.example.sipintar.data.model.UserPatch
import com.example.sipintar.data.remote.ProgressBody
import com.example.sipintar.data.remote.SiPintarApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import com.example.sipintar.notify.QuizNotice
import java.time.LocalDate
import java.util.TimeZone

class AppException(message: String, val status: Int? = null) : Exception(message)

class Repository(
    private val api: SiPintarApi,
    private val session: SessionStore,
    private val json: Json,
) {
    // Topics are static server config; cache them for the process lifetime.
    private var topicsCache: List<Topic>? = null
    private val pendingQuizzes = java.util.concurrent.ConcurrentHashMap<String, Quiz>()

    /** App-level side effects that need a Context; set by AppContainer. */
    var onReminderHourChanged: (Int) -> Unit = {}
    var onSignedOut: () -> Unit = {}
    var onQuizResult: (attemptId: String, score: Int, title: String, body: String) -> Unit = { _, _, _, _ -> }

    private val _user = MutableStateFlow<User?>(null)
    val user: StateFlow<User?> = _user.asStateFlow()

    /** Bumped after any XP-earning action so screens showing progress refresh. */
    private val _progressVersion = MutableStateFlow(0)
    val progressVersion: StateFlow<Int> = _progressVersion.asStateFlow()

    suspend fun startAuth(name: String, email: String) = call {
        api.authStart(AuthStartRequest(name.trim(), email.trim().lowercase(), TimeZone.getDefault().id))
    }

    suspend fun verify(email: String, code: String) = call {
        val res = api.authVerify(AuthVerifyRequest(email.trim().lowercase(), code.trim()))
        session.save(res.token)
        _user.value = res.user
        res.user
    }

    suspend fun logout() {
        runCatching { api.logout() }
        clearLocal()
    }

    suspend fun deleteAccount() = call {
        api.deleteMe().ensureSuccess()
        clearLocal()
    }

    suspend fun clearLocal() {
        session.clear()
        _user.value = null
        onSignedOut()
        topicsCache = null
    }

    suspend fun me(): Result<User> = call {
        val me = api.me()
        // Keep the server timezone in sync when the student travels.
        val tz = TimeZone.getDefault().id
        (if (me.timezone != tz) api.updateMe(UserPatch(timezone = tz)) else me).also { _user.value = it }
    }

    suspend fun updateMe(patch: UserPatch) = call {
        api.updateMe(patch).also {
            _user.value = it
            if (patch.reminderHour != null) onReminderHourChanged(it.reminderHour)
        }
    }

    suspend fun progress(): Result<Progress> = call { api.progress() }

    suspend fun rank(): Result<RankView> = call { api.rank() }

    suspend fun notifications(): Result<List<PhoneNotification>> = call { api.notifications().items }

    suspend fun topics(): Result<List<Topic>> = call {
        topicsCache ?: api.topics().also { topicsCache = it }
    }

    suspend fun leaderboard(): Result<Leaderboard> = call { api.leaderboard() }

    suspend fun chats(topicId: String? = null): Result<List<Conversation>> = call { api.chats(topicId) }

    /** [seed] becomes the first user message, e.g. a quiz question or photo text handed to the tutor. */
    suspend fun createChat(
        topicId: String,
        mode: ConversationMode = ConversationMode.Normal,
        seed: String? = null,
    ): Result<Conversation> = call {
        val m = mode.wire.takeIf { mode != ConversationMode.Normal }
        api.createChat(CreateChatRequest(topicId, m, seed?.trim()?.takeIf { it.isNotEmpty() }))
    }

    suspend fun setChatMode(id: String, mode: ConversationMode): Result<Conversation> = call {
        api.updateChat(id, UpdateChatRequest(mode.wire))
    }

    suspend fun chat(id: String): Result<ChatDetail> = call { api.chat(id) }

    suspend fun send(
        id: String,
        content: String,
        mode: ChatMode,
        intent: TutorIntent? = null,
    ): Result<SendMessageResponse> = call {
        api.sendMessage(id, SendMessageRequest(content, mode.wire, intent?.wire)).also { _progressVersion.value++ }
    }

    suspend fun deleteChat(id: String) = call { api.deleteChat(id).ensureSuccess() }

    suspend fun createQuiz(
        topicId: String,
        difficulty: Difficulty,
        count: Int,
        focus: String?,
        source: QuizSource? = null,
    ): Result<Quiz> = call {
        api.createQuiz(CreateQuizRequest(topicId, difficulty.wire, count, focus?.trim()?.takeIf { it.isNotEmpty() }, source))
    }

    /** Hands a quiz made on a feature screen (photo, PDF, lecture) to the quiz screen, which only takes ids. */
    fun stashQuiz(quiz: Quiz) { pendingQuizzes[quiz.id] = quiz }

    fun takeQuiz(id: String): Quiz? = pendingQuizzes.remove(id)

    suspend fun submitQuiz(id: String, answers: List<Int>): Result<SubmitQuizResponse> = call {
        api.submitQuiz(id, SubmitQuizRequest(answers)).also {
            _progressVersion.value++
            val u = _user.value
            if (QuizNotice.shouldPost(u?.notifyQuizResult != false, u?.vacationStart, u?.vacationEnd, LocalDate.now())) {
                val a = it.attempt
                val topic = topicsCache?.firstOrNull { t -> t.id == a.topicId }?.name ?: "kamu"
                val (title, body) = QuizNotice.copy(topic, a.score, a.correct, a.total, it.reward.xpAwarded)
                onQuizResult(a.id, a.score, title, body)
            }
        }
    }

    suspend fun attempts(): Result<List<QuizAttempt>> = call { api.attempts() }

    suspend fun attempt(id: String): Result<AttemptDetail> = call { api.attempt(id) }

    suspend fun explain(quizId: String, questionIndex: Int, chosenIndex: Int): Result<Explanation> = call {
        api.explain(quizId, ExplainRequest(questionIndex, chosenIndex))
    }

    suspend fun reviewSummary(): Result<ReviewSummary> = call { api.reviewSummary() }

    suspend fun reviewDue(limit: Int = 20): Result<List<ReviewCard>> = call { api.reviewDue(limit) }

    suspend fun gradeCard(id: String, grade: ReviewGrade): Result<GradeResponse> = call {
        api.gradeCard(id, GradeRequest(grade.wire)).also { _progressVersion.value++ }
    }

    /** Saves a lecture's flashcards to the review deck; returns how many were added. */
    suspend fun saveLectureCards(lectureId: String): Result<Int> = call {
        api.saveCards(SaveCardsRequest("lecture", lectureId)).added
    }

    /** [jpeg] must already be downscaled to 1600px on the long edge (server limit 4 MB). */
    suspend fun extractPhoto(jpeg: ByteArray, topicId: String, mimeType: String = "image/jpeg"): Result<VisionExtract> = call {
        val part = MultipartBody.Part.createFormData("image", "photo.${mimeType.substringAfter('/')}", jpeg.toRequestBody(mimeType.toMediaType()))
        api.visionExtract(part, topicId.toTextPart())
    }

    suspend fun uploadPdf(
        bytes: ByteArray,
        filename: String,
        topicId: String,
        onProgress: ((Float) -> Unit)? = null,
    ): Result<StudySource> = call {
        val body = bytes.toRequestBody(PDF).let { if (onProgress != null) ProgressBody(it, onProgress) else it }
        val part = MultipartBody.Part.createFormData("file", filename, body)
        api.uploadPdf(part, topicId.toTextPart())
    }

    suspend fun streakRepair(): Result<StreakRepair> = call { api.streakRepair() }

    /** Uploads an AAC/MPEG-4 recording; [marks] are elapsed seconds the student bookmarked. */
    suspend fun uploadLecture(
        audio: File,
        topicId: String,
        marks: List<Int>,
        durationSec: Int,
        onProgress: ((Float) -> Unit)? = null,
    ): Result<Lecture> = call {
        val body = audio.asRequestBody(M4A).let { if (onProgress != null) ProgressBody(it, onProgress) else it }
        val part = MultipartBody.Part.createFormData("audio", audio.name, body)
        api.createLecture(part, topicId.toTextPart(), json.encodeToString(marks).toTextPart(), durationSec.toString().toTextPart())
    }

    suspend fun lectures(): Result<List<Lecture>> = call { api.lectures() }

    suspend fun lecture(id: String): Result<Lecture> = call { api.lecture(id) }

    suspend fun deleteLecture(id: String) = call { api.deleteLecture(id).ensureSuccess() }

    suspend fun exams(): Result<List<Exam>> = call { api.exams() }

    /** [examDate] is `YYYY-MM-DD`. */
    suspend fun createExam(topicId: String, title: String, examDate: String, intensity: ExamIntensity): Result<Exam> = call {
        api.createExam(ExamRequest(topicId, title.trim(), examDate, intensity.wire))
    }

    suspend fun updateExam(
        id: String,
        title: String? = null,
        examDate: String? = null,
        intensity: ExamIntensity? = null,
    ): Result<Exam> = call {
        api.updateExam(id, ExamPatch(title?.trim(), examDate, intensity?.wire))
    }

    suspend fun deleteExam(id: String) = call { api.deleteExam(id).ensureSuccess() }

    /** [days] is 3, 7 or 14; the vacation starts today. */
    suspend fun startVacation(days: Int): Result<User> = call {
        api.startVacation(VacationRequest(days)).also { _user.value = it }
    }

    suspend fun endVacation(): Result<User> = call { api.endVacation().also { _user.value = it } }

    private fun String.toTextPart() = toRequestBody(TEXT)

    private fun retrofit2.Response<Unit>.ensureSuccess() {
        if (!isSuccessful) throw HttpException(this)
    }

    private suspend fun <T> call(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        if (e.code() == 401) clearLocal()
        Result.failure(AppException(messageFor(e), e.code()))
    } catch (e: IOException) {
        Result.failure(AppException("Tidak bisa terhubung ke server. Periksa koneksi internetmu."))
    } catch (e: Exception) {
        Result.failure(AppException("Terjadi kesalahan. Coba lagi sebentar lagi."))
    }

    private companion object {
        val TEXT = "text/plain".toMediaType()
        val PDF = "application/pdf".toMediaType()
        val M4A = "audio/mp4".toMediaType()
    }

    private fun messageFor(e: HttpException): String {
        // FastAPI returns {"detail": "..."}; validation errors use a list, so fall back to a generic message.
        val detail = runCatching {
            val body = e.response()?.errorBody()?.string().orEmpty()
            (json.parseToJsonElement(body).jsonObject["detail"] as? JsonPrimitive)?.content
        }.getOrNull()
        return detail ?: when (e.code()) {
            401 -> "Sesi berakhir. Silakan masuk lagi."
            404 -> "Data tidak ditemukan."
            413 -> "Berkas terlalu besar."
            415 -> "Format berkas tidak didukung."
            422 -> "Periksa kembali isian kamu."
            429 -> "Terlalu banyak permintaan. Tunggu sebentar ya."
            in 500..599 -> "Server sedang bermasalah. Coba lagi nanti."
            else -> "Terjadi kesalahan (${e.code()})."
        }
    }
}
