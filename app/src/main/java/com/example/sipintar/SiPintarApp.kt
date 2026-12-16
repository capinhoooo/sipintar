package com.example.sipintar

import android.app.Application
import com.example.sipintar.data.Repository
import com.example.sipintar.data.local.SessionStore
import com.example.sipintar.data.remote.SiJson
import com.example.sipintar.data.remote.SiPintarApi
import com.example.sipintar.notify.Notifier
import com.example.sipintar.notify.Poses
import com.example.sipintar.notify.ReminderScheduler
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class SiPintarApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.ensureChannels(this)
    }
}

class AppContainer(app: Application) {
    private val json = SiJson

    val session = SessionStore(app)

    private val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val token = session.token
            val request = if (token != null) {
                chain.request().newBuilder().header("Authorization", "Bearer $token").build()
            } else {
                chain.request()
            }
            // Transcribing and summarizing up to 90 minutes of lecture audio outlasts the default timeout.
            val slow = request.method == "POST" && request.url.encodedPath.endsWith("/lectures")
            (if (slow) chain.withReadTimeout(5, TimeUnit.MINUTES) else chain).proceed(request)
        }
        .apply {
            // Headers only: bodies carry chat content and OTP codes.
            if (BuildConfig.DEBUG) addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC))
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        // Quiz generation with 15 questions can take a while on the LLM side.
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private val api: SiPintarApi = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(SiPintarApi::class.java)

    val repository = Repository(api, session, json).apply {
        onReminderHourChanged = { ReminderScheduler.schedule(app, it) }
        onSignedOut = { ReminderScheduler.cancel(app) }
        // The results screen already shows the score; only notify when the student left the app meanwhile.
        onQuizResult = { id, score, title, body ->
            if (!Notifier.appInForeground()) Notifier.post(app, Notifier.QUIZ, id.hashCode(), title, body, pose = Poses.forScore(score))
        }
    }
}
