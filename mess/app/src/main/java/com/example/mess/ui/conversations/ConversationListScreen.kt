package com.example.mess.ui.conversations

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mess.data.api.Conversation
import com.example.mess.data.api.RetrofitClient
import com.example.mess.data.api.formatTimestamp
import com.example.mess.data.prefs.PreferencesManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationListScreen(
    onConversationClick: (Int, Int, String) -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferencesManager(context) }
    val currentUserId = remember { prefs.getUserId() }
    //val currentDisplayName = remember { prefs.getDisplayName() ?: "Mon compte" }

    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var searchUsername by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var isInitialLoading by remember { mutableStateOf(true) }

    // Fonction de chargement
    suspend fun loadConversations() {
        try {
            Log.d("ConversationList", "Fetching conversations for user: $currentUserId")
            val list = RetrofitClient.instance.getConversations(currentUserId)
            conversations = list
        } catch (e: Exception) {
            Log.e("ConversationList", "Error loading conversations", e)
        } finally {
            isInitialLoading = false
        }
    }

    // Rafraîchissement automatique
    LaunchedEffect(Unit) {
        if (currentUserId == -1) {
            Toast.makeText(context, "Erreur d'authentification", Toast.LENGTH_SHORT).show()
            onLogout()
            return@LaunchedEffect
        }
        while(true) {
            loadConversations()
            delay(3000)
        }
    }

    Scaffold(
        //affiche du header au niveau de message quoi
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Messages")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        prefs.clear()
                        onLogout()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Logout")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "New Chat")
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (isInitialLoading && conversations.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (conversations.isEmpty()) {
                Text(
                    text = "Aucune conversation", 
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.Gray
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(conversations) { conv ->
                        ConversationItem(conv) {
                            onConversationClick(conv.conversationId, conv.otherUserId, conv.otherDisplay)
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp), 
                            thickness = 0.5.dp, 
                            color = Color.LightGray
                        )
                    }
                }
            }
        }

        if (showAddDialog) {
            AlertDialog(
                onDismissRequest = { 
                    showAddDialog = false
                    searchUsername = ""
                },
                title = { Text("Nouvelle conversation") },
                text = {
                    Column {
                        Text("Entrez le nom d'utilisateur exact :")
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = searchUsername,
                            onValueChange = { searchUsername = it },
                            label = { Text("Nom d'utilisateur") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scope.launch {
                                isSearching = true
                                try {
                                    val allUsers = RetrofitClient.instance.getUsers()
                                    val targetUser = allUsers.find { it.username == searchUsername.trim() }
                                    if (targetUser != null) {
                                        if (targetUser.id == currentUserId) {
                                            Toast.makeText(context, "C'est vous !", Toast.LENGTH_SHORT).show()
                                        } else {
                                            val res = RetrofitClient.instance.createConversation(currentUserId, targetUser.id)
                                            showAddDialog = false
                                            onConversationClick(res.conversationId, targetUser.id, targetUser.displayName)
                                        }
                                    } else {
                                        Toast.makeText(context, "Utilisateur introuvable", Toast.LENGTH_SHORT).show()
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Erreur de recherche", Toast.LENGTH_SHORT).show()
                                } finally {
                                    isSearching = false
                                }
                            }
                        },
                        enabled = !isSearching && searchUsername.isNotBlank()
                    ) {
                        Text("Démarrer")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAddDialog = false }) { Text("Annuler") }
                }
            )
        }
    }
}

@Composable
fun ConversationItem(conversation: Conversation, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = conversation.otherDisplay, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    text = formatTimestamp(conversation.lastMessageAt),
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = conversation.lastMessage ?: "Commencer la discussion",
                maxLines = 1,
                fontSize = 14.sp,
                color = Color.DarkGray
            )
        }
    }
}
