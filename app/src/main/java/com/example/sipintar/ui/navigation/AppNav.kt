package com.example.sipintar.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.sipintar.AppContainer
import com.example.sipintar.ui.chat.ChatScreen
import com.example.sipintar.ui.exam.ExamScreen
import com.example.sipintar.ui.lecture.LectureDetailScreen
import com.example.sipintar.ui.lecture.LectureRecordScreen
import com.example.sipintar.ui.notes.NotesScreen
import com.example.sipintar.ui.photo.PhotoScreen
import com.example.sipintar.ui.streak.StreakRepairScreen
import com.example.sipintar.ui.vacation.VacationScreen
import com.example.sipintar.ui.review.ReviewHubScreen
import com.example.sipintar.ui.review.ReviewSessionScreen
import com.example.sipintar.ui.home.MainScreen
import com.example.sipintar.ui.kenalan.KenalanScreen
import com.example.sipintar.ui.onboarding.OnboardingScreen
import com.example.sipintar.ui.quiz.AttemptReviewScreen
import com.example.sipintar.ui.quiz.QuizScreen
import com.example.sipintar.ui.theme.SiTheme
import com.example.sipintar.ui.topic.TopicScreen
import kotlinx.serialization.Serializable

@Serializable object OnboardingRoute
@Serializable object MainRoute
@Serializable data class TopicRoute(val topicId: String)
@Serializable data class ChatRoute(val topicId: String, val chatId: String? = null)
/** [quizId] opens a quiz already generated and stashed in the repository, skipping setup. */
@Serializable data class QuizRoute(val topicId: String, val quizId: String? = null)
@Serializable data class AttemptRoute(val attemptId: String)

/** Fixed routes for the feature screens (spec feature table) so separately built screens link up. */
object FeatureRoutes {
    const val REVIEW = "review"
    const val REVIEW_SESSION = "review/session"
    /** Session pattern; [ARG_ATTEMPT_ID] is optional and switches to practicing that attempt's wrong answers. */
    const val REVIEW_SESSION_PATTERN = "review/session?attemptId={attemptId}"
    const val PHOTO = "photo?topicId={topicId}"
    const val NOTES = "notes?topicId={topicId}"
    const val STREAK_REPAIR = "streak-repair"
    const val LECTURE = "lecture?topicId={topicId}"
    const val LECTURE_DETAIL = "lecture/{lectureId}"
    const val EXAM = "exam"
    const val VACATION = "vacation"
    const val KENALAN = "kenalan"
    const val ARG_TOPIC_ID = "topicId"
    const val ARG_LECTURE_ID = "lectureId"
    const val ARG_ATTEMPT_ID = "attemptId"
    const val DEEP_LINK_STREAK_REPAIR = "sipintar://streak-repair"

    fun practice(attemptId: String) = "review/session?attemptId=$attemptId"
    fun photo(topicId: String) = "photo?topicId=$topicId"
    fun notes(topicId: String) = "notes?topicId=$topicId"
    fun lecture(topicId: String) = "lecture?topicId=$topicId"
    fun lectureDetail(lectureId: String) = "lecture/$lectureId"
}

/** Callbacks screens use to move around, so they never touch the NavController directly. */
class Navigator(private val nav: NavHostController) {
    fun back() { nav.popBackStack() }
    fun topic(id: String) = nav.navigate(TopicRoute(id))
    fun chat(topicId: String, chatId: String? = null) = nav.navigate(ChatRoute(topicId, chatId))
    fun quiz(topicId: String) = nav.navigate(QuizRoute(topicId))
    fun playQuiz(topicId: String, quizId: String) = nav.navigate(QuizRoute(topicId, quizId))
    fun photo(topicId: String) = nav.navigate(FeatureRoutes.photo(topicId))
    fun notes(topicId: String) = nav.navigate(FeatureRoutes.notes(topicId))
    fun lecture(topicId: String) = nav.navigate(FeatureRoutes.lecture(topicId))
    /** Replaces the recording screen so back from the result does not return to an empty recorder. */
    fun lectureResult(lectureId: String) = nav.navigate(FeatureRoutes.lectureDetail(lectureId)) {
        popUpTo(FeatureRoutes.LECTURE) { inclusive = true }
    }
    fun streakRepair() = nav.navigate(FeatureRoutes.STREAK_REPAIR)
    fun vacation() = nav.navigate(FeatureRoutes.VACATION)
    fun kenalan() = nav.navigate(FeatureRoutes.KENALAN)
    fun attempt(id: String) = nav.navigate(AttemptRoute(id))
    fun review() = nav.navigate(FeatureRoutes.REVIEW)
    fun reviewSession() = nav.navigate(FeatureRoutes.REVIEW_SESSION)
    fun practice(attemptId: String) = nav.navigate(FeatureRoutes.practice(attemptId))
    fun exam() = nav.navigate(FeatureRoutes.EXAM)
    /** Leaves a finished review session for Home, dropping the session from the back stack. */
    fun home() { if (!nav.popBackStack(MainRoute, inclusive = false)) toMain() }
    fun toMain() = nav.navigate(MainRoute) { popUpTo(0) { inclusive = true } }
    fun toOnboarding() = nav.navigate(OnboardingRoute) { popUpTo(0) { inclusive = true } }
}

@Composable
fun AppNav(container: AppContainer, startSignedIn: Boolean) {
    val nav = rememberNavController()
    val navigator = remember(nav) { Navigator(nav) }
    val token by container.session.tokenFlow.collectAsState(initial = if (startSignedIn) "" else null)

    // Any 401 clears the token; send the student back to onboarding.
    LaunchedEffect(token) {
        if (token == null && nav.currentDestination?.hasRoute<OnboardingRoute>() == false) navigator.toOnboarding()
    }

    val repo = container.repository
    NavHost(
        navController = nav,
        startDestination = if (startSignedIn) MainRoute else OnboardingRoute,
        modifier = Modifier.fillMaxSize().background(SiTheme.colors.background),
        enterTransition = { slideInHorizontally(tween(320)) { it / 4 } + fadeIn(tween(320)) },
        exitTransition = { fadeOut(tween(200)) },
        popEnterTransition = { fadeIn(tween(320)) },
        popExitTransition = { slideOutHorizontally(tween(320)) { it / 4 } + fadeOut(tween(260)) },
    ) {
        composable<OnboardingRoute> { OnboardingScreen(repo, onDone = navigator::toMain) }
        composable<MainRoute> { MainScreen(repo, navigator) }
        composable<TopicRoute> { TopicScreen(repo, it.toRoute<TopicRoute>().topicId, navigator) }
        composable<ChatRoute> {
            val r = it.toRoute<ChatRoute>()
            ChatScreen(repo, r.topicId, r.chatId, navigator)
        }
        composable<QuizRoute> {
            val r = it.toRoute<QuizRoute>()
            QuizScreen(repo, r.topicId, navigator, r.quizId)
        }
        composable<AttemptRoute> {
            val id = it.toRoute<AttemptRoute>().attemptId
            AttemptReviewScreen(repo, id, navigator, onPractice = { navigator.practice(id) })
        }
        composable(FeatureRoutes.REVIEW) { ReviewHubScreen(repo, navigator) }
        composable(
            FeatureRoutes.REVIEW_SESSION_PATTERN,
            arguments = listOf(navArgument(FeatureRoutes.ARG_ATTEMPT_ID) { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { ReviewSessionScreen(repo, it.arguments?.getString(FeatureRoutes.ARG_ATTEMPT_ID), navigator) }
        composable(FeatureRoutes.EXAM) { ExamScreen(repo, navigator) }
        val topicArg = listOf(navArgument(FeatureRoutes.ARG_TOPIC_ID) { type = NavType.StringType })
        composable(FeatureRoutes.PHOTO, arguments = topicArg) {
            PhotoScreen(repo, it.arguments?.getString(FeatureRoutes.ARG_TOPIC_ID).orEmpty(), navigator)
        }
        composable(FeatureRoutes.NOTES, arguments = topicArg) {
            NotesScreen(repo, it.arguments?.getString(FeatureRoutes.ARG_TOPIC_ID).orEmpty(), navigator)
        }
        composable(FeatureRoutes.LECTURE, arguments = topicArg) {
            LectureRecordScreen(repo, it.arguments?.getString(FeatureRoutes.ARG_TOPIC_ID).orEmpty(), navigator)
        }
        composable(
            FeatureRoutes.LECTURE_DETAIL,
            arguments = listOf(navArgument(FeatureRoutes.ARG_LECTURE_ID) { type = NavType.StringType }),
        ) { LectureDetailScreen(repo, it.arguments?.getString(FeatureRoutes.ARG_LECTURE_ID).orEmpty(), navigator) }
        composable(
            FeatureRoutes.STREAK_REPAIR,
            deepLinks = listOf(navDeepLink { uriPattern = FeatureRoutes.DEEP_LINK_STREAK_REPAIR }),
        ) { StreakRepairScreen(repo, navigator) }
        composable(FeatureRoutes.VACATION) { VacationScreen(repo, navigator) }
        composable(FeatureRoutes.KENALAN) { KenalanScreen(navigator::back) }
    }
}
