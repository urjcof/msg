package com.example.mess

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.mess.data.prefs.PreferencesManager
import com.example.mess.ui.theme.MessTheme
import com.example.mess.ui.login.LoginScreen
import com.example.mess.ui.register.RegisterScreen
import com.example.mess.ui.conversations.ConversationListScreen
import com.example.mess.ui.chat.ChatScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MessTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val prefs = PreferencesManager(LocalContext.current)
                    val startDestination = if (prefs.isLoggedIn()) "conversations" else "login"
                    ChatApp(startDestination)
                }
            }
        }
    }
}

@Composable
fun ChatApp(startDestination: String) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = startDestination) {
        composable("login") {
            LoginScreen(
                onNavigateToRegister = { navController.navigate("register") },
                onLoginSuccess = { 
                    navController.navigate("conversations") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }
        composable("register") {
            RegisterScreen(
                onNavigateToLogin = { navController.popBackStack() },
                onRegisterSuccess = { 
                    navController.navigate("conversations") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }
        composable("conversations") {
            ConversationListScreen(
                onConversationClick = { conversationId, otherId, otherDisplay ->
                    navController.navigate("chat/$conversationId/$otherId/$otherDisplay")
                },
                onLogout = {
                    navController.navigate("login") {
                        popUpTo("conversations") { inclusive = true }
                    }
                }
            )
        }
        composable(
            route = "chat/{conversationId}/{otherUserId}/{otherDisplayName}",
            arguments = listOf(
                navArgument("conversationId") { type = NavType.IntType },
                navArgument("otherUserId") { type = NavType.IntType },
                navArgument("otherDisplayName") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val conversationId = backStackEntry.arguments?.getInt("conversationId") ?: 0
            val otherUserId = backStackEntry.arguments?.getInt("otherUserId") ?: 0
            val otherDisplayName = backStackEntry.arguments?.getString("otherDisplayName") ?: ""
            ChatScreen(
                conversationId = conversationId,
                otherUserId = otherUserId,
                otherDisplayName = otherDisplayName,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
