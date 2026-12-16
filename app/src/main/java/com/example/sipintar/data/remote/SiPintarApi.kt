package com.example.sipintar.data.remote

import com.example.sipintar.data.model.AttemptDetail
import com.example.sipintar.data.model.Exam
import com.example.sipintar.data.model.ExamPatch
import com.example.sipintar.data.model.ExamRequest
import com.example.sipintar.data.model.ExplainRequest
import com.example.sipintar.data.model.Explanation
import com.example.sipintar.data.model.GradeRequest
import com.example.sipintar.data.model.GradeResponse
import com.example.sipintar.data.model.Lecture
import com.example.sipintar.data.model.ReviewCard
import com.example.sipintar.data.model.ReviewSummary
import com.example.sipintar.data.model.SaveCardsRequest
import com.example.sipintar.data.model.SaveCardsResponse
import com.example.sipintar.data.model.StreakRepair
import com.example.sipintar.data.model.StudySource
import com.example.sipintar.data.model.UpdateChatRequest
import com.example.sipintar.data.model.VacationRequest
import com.example.sipintar.data.model.VisionExtract
import com.example.sipintar.data.model.AuthStartRequest
import com.example.sipintar.data.model.AuthStartResponse
import com.example.sipintar.data.model.AuthVerifyRequest
import com.example.sipintar.data.model.AuthVerifyResponse
import com.example.sipintar.data.model.ChatDetail
import com.example.sipintar.data.model.Conversation
import com.example.sipintar.data.model.CreateChatRequest
import com.example.sipintar.data.model.CreateQuizRequest
import com.example.sipintar.data.model.Leaderboard
import com.example.sipintar.data.model.NotificationList
import com.example.sipintar.data.model.RankView
import com.example.sipintar.data.model.Progress
import com.example.sipintar.data.model.Quiz
import com.example.sipintar.data.model.QuizAttempt
import com.example.sipintar.data.model.SendMessageRequest
import com.example.sipintar.data.model.SendMessageResponse
import com.example.sipintar.data.model.SubmitQuizRequest
import com.example.sipintar.data.model.SubmitQuizResponse
import com.example.sipintar.data.model.Topic
import com.example.sipintar.data.model.User
import com.example.sipintar.data.model.UserPatch
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface SiPintarApi {
    @POST("auth/start")
    suspend fun authStart(@Body body: AuthStartRequest): AuthStartResponse

    @POST("auth/verify")
    suspend fun authVerify(@Body body: AuthVerifyRequest): AuthVerifyResponse

    @POST("auth/logout")
    suspend fun logout(): Response<Unit>

    @GET("me")
    suspend fun me(): User

    @PATCH("me")
    suspend fun updateMe(@Body body: UserPatch): User

    @DELETE("me")
    suspend fun deleteMe(): Response<Unit>

    @GET("me/rank")
    suspend fun rank(): RankView

    @GET("me/notifications")
    suspend fun notifications(): NotificationList

    @GET("me/progress")
    suspend fun progress(): Progress

    @GET("topics")
    suspend fun topics(): List<Topic>

    @GET("leaderboard")
    suspend fun leaderboard(): Leaderboard

    @GET("chats")
    suspend fun chats(@Query("topic_id") topicId: String? = null): List<Conversation>

    @POST("chats")
    suspend fun createChat(@Body body: CreateChatRequest): Conversation

    @GET("chats/{id}")
    suspend fun chat(@Path("id") id: String): ChatDetail

    @POST("chats/{id}/messages")
    suspend fun sendMessage(@Path("id") id: String, @Body body: SendMessageRequest): SendMessageResponse

    @PATCH("chats/{id}")
    suspend fun updateChat(@Path("id") id: String, @Body body: UpdateChatRequest): Conversation

    @DELETE("chats/{id}")
    suspend fun deleteChat(@Path("id") id: String): Response<Unit>

    @POST("quizzes")
    suspend fun createQuiz(@Body body: CreateQuizRequest): Quiz

    @POST("quizzes/{id}/submit")
    suspend fun submitQuiz(@Path("id") id: String, @Body body: SubmitQuizRequest): SubmitQuizResponse

    @GET("quizzes/attempts")
    suspend fun attempts(): List<QuizAttempt>

    @GET("quizzes/attempts/{id}")
    suspend fun attempt(@Path("id") id: String): AttemptDetail

    @POST("quizzes/{id}/explain")
    suspend fun explain(@Path("id") quizId: String, @Body body: ExplainRequest): Explanation

    @GET("review/summary")
    suspend fun reviewSummary(): ReviewSummary

    @GET("review/due")
    suspend fun reviewDue(@Query("limit") limit: Int): List<ReviewCard>

    @POST("review/cards/{id}/grade")
    suspend fun gradeCard(@Path("id") id: String, @Body body: GradeRequest): GradeResponse

    @POST("review/cards")
    suspend fun saveCards(@Body body: SaveCardsRequest): SaveCardsResponse

    // Text parts are RequestBody so the JSON converter does not quote them.
    @Multipart
    @POST("vision/extract")
    suspend fun visionExtract(@Part image: MultipartBody.Part, @Part("topic_id") topicId: RequestBody): VisionExtract

    @Multipart
    @POST("sources/pdf")
    suspend fun uploadPdf(@Part file: MultipartBody.Part, @Part("topic_id") topicId: RequestBody): StudySource

    @GET("me/streak-repair")
    suspend fun streakRepair(): StreakRepair

    @Multipart
    @POST("lectures")
    suspend fun createLecture(
        @Part audio: MultipartBody.Part,
        @Part("topic_id") topicId: RequestBody,
        @Part("marks") marks: RequestBody,
        @Part("duration_sec") durationSec: RequestBody,
    ): Lecture

    @GET("lectures")
    suspend fun lectures(): List<Lecture>

    @GET("lectures/{id}")
    suspend fun lecture(@Path("id") id: String): Lecture

    @DELETE("lectures/{id}")
    suspend fun deleteLecture(@Path("id") id: String): Response<Unit>

    @GET("exams")
    suspend fun exams(): List<Exam>

    @POST("exams")
    suspend fun createExam(@Body body: ExamRequest): Exam

    @PATCH("exams/{id}")
    suspend fun updateExam(@Path("id") id: String, @Body body: ExamPatch): Exam

    @DELETE("exams/{id}")
    suspend fun deleteExam(@Path("id") id: String): Response<Unit>

    @POST("me/vacation")
    suspend fun startVacation(@Body body: VacationRequest): User

    @DELETE("me/vacation")
    suspend fun endVacation(): User
}
