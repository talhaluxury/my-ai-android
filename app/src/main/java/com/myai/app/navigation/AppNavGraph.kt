package com.myai.app.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.myai.app.SplashScreen
import com.myai.feature.chat.ChatScreen
import com.myai.feature.conversations.ConversationsScreen
import com.myai.feature.models.ModelsScreen
import com.myai.feature.settings.SettingsScreen

object Routes {
    const val SPLASH = "splash"
    const val CONVERSATIONS = "conversations"
    const val CHAT = "chat/{id}"
    const val MODELS = "models"
    const val SETTINGS = "settings"
    fun chat(id: String) = "chat/$id"
}

@Composable
fun AppNavGraph() {
    val nav = rememberNavController()
    NavHost(
        navController = nav,
        startDestination = Routes.SPLASH,
        enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 } },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 12 } },
    ) {
        composable(
            Routes.SPLASH,
            enterTransition = { fadeIn(tween(0)) },
            exitTransition = { fadeOut(tween(300)) },
        ) {
            SplashScreen(onFinished = {
                nav.navigate(Routes.CONVERSATIONS) { popUpTo(Routes.SPLASH) { inclusive = true } }
            })
        }
        composable(Routes.CONVERSATIONS) {
            ConversationsScreen(
                onOpenChat = { nav.navigate(Routes.chat(it)) },
                onOpenModels = { nav.navigate(Routes.MODELS) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(
            Routes.CHAT,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) {
            ChatScreen(
                onBack = { nav.popBackStack() },
                onOpenModels = { nav.navigate(Routes.MODELS) },
            )
        }
        composable(Routes.MODELS) {
            ModelsScreen(onBack = { nav.popBackStack() }, onOpenSettings = { nav.navigate(Routes.SETTINGS) })
        }
        composable(Routes.SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }) }
    }
}
