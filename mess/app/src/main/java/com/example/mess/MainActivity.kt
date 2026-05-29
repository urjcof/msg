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
import androidx.core.view.WindowCompat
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
import com.example.mess.ui.profile.ProfileScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        WindowCompat.setDecorFitsSystemWindows(window, false)
        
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
                onConversationClick = { conversationId, groupName ->
                    navController.navigate("chat/$conversationId/$groupName")
                },
                onLogout = {
                    navController.navigate("login") {
                        popUpTo("conversations") { inclusive = true }
                    }
                },
                onNavigateToProfile = {
                    navController.navigate("profile")
                }
            )
        }
        composable("profile") {
            ProfileScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            route = "chat/{conversationId}/{groupName}",
            arguments = listOf(
                navArgument("conversationId") { type = NavType.IntType },
                navArgument("groupName") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val conversationId = backStackEntry.arguments?.getInt("conversationId") ?: 0
            val groupName = backStackEntry.arguments?.getString("groupName") ?: ""
            ChatScreen(
                conversationId = conversationId,
                groupName = groupName,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
