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
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mess.data.api.*
import com.example.mess.data.prefs.PreferencesManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationListScreen(
    onConversationClick: (Int, String) -> Unit,
    onLogout: () -> Unit,
    onNavigateToProfile: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferencesManager(context) }
    val currentUserId = remember { prefs.getUserId() }
    val currentDisplayName = remember { prefs.getDisplayName() ?: "Mon compte" }

    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var groupName by remember { mutableStateOf("") }
    var joinId by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }
    var isInitialLoading by remember { mutableStateOf(true) }

    suspend fun loadConversations() {
        try {
            val list = RetrofitClient.instance.getConversations(currentUserId)
            conversations = list
        } catch (e: Exception) {
            Log.e("ConversationList", "Error", e)
        } finally {
            isInitialLoading = false
        }
    }

    LaunchedEffect(Unit) {
        while(true) {
            loadConversations()
            delay(3000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Mes Discussions")
                        Text(
                            text = "Connecté : $currentDisplayName",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToProfile) {
                        Icon(Icons.Default.Person, contentDescription = "Profil")
                    }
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
            Column(horizontalAlignment = Alignment.End) {
                // Bouton Rejoindre
                SmallFloatingActionButton(
                    onClick = { showJoinGroupDialog = true },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(Icons.Default.Link, contentDescription = "Rejoindre par ID")
                }
                Spacer(modifier = Modifier.height(16.dp))
                // Bouton Créer
                FloatingActionButton(onClick = { showCreateGroupDialog = true }) {
                    Icon(Icons.Default.GroupAdd, contentDescription = "Nouveau Groupe")
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (isInitialLoading && conversations.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (conversations.isEmpty()) {
                Text("Aucune discussion", modifier = Modifier.align(Alignment.Center), color = Color.Gray)
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(conversations) { conv ->
                        ConversationItem(conv) {
                            onConversationClick(conv.conversationId, conv.name)
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp)
                    }
                }
            }
        }

        // Dialogue Création
        if (showCreateGroupDialog) {
            AlertDialog(
                onDismissRequest = { showCreateGroupDialog = false },
                title = { Text("Créer un groupe") },
                text = {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text("Nom du groupe") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scope.launch {
                                isProcessing = true
                                try {
                                    val res = RetrofitClient.instance.createConversation(
                                        ConversationCreateRequest(name = groupName, createdBy = currentUserId)
                                    )
                                    showCreateGroupDialog = false
                                    onConversationClick(res.conversationId, groupName)
                                    groupName = ""
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Erreur de création", Toast.LENGTH_SHORT).show()
                                } finally {
                                    isProcessing = false
                                }
                            }
                        },
                        enabled = !isProcessing && groupName.isNotBlank()
                    ) {
                        Text("Créer")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateGroupDialog = false }) { Text("Annuler") }
                }
            )
        }

        // Dialogue Rejoindre
        if (showJoinGroupDialog) {
            AlertDialog(
                onDismissRequest = { showJoinGroupDialog = false },
                title = { Text("Rejoindre un groupe") },
                text = {
                    OutlinedTextField(
                        value = joinId,
                        onValueChange = { if (it.all { char -> char.isDigit() }) joinId = it },
                        label = { Text("ID de la discussion") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val id = joinId.toIntOrNull()
                            if (id != null) {
                                scope.launch {
                                    isProcessing = true
                                    try {
                                        RetrofitClient.instance.addUserToConversation(id, AddUserRequest(currentUserId))
                                        showJoinGroupDialog = false
                                        joinId = ""
                                        // On rafraîchit la liste pour voir le groupe
                                        loadConversations()
                                        Toast.makeText(context, "Discussion rejointe !", Toast.LENGTH_SHORT).show()
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "ID invalide ou déjà membre", Toast.LENGTH_SHORT).show()
                                    } finally {
                                        isProcessing = false
                                    }
                                }
                            }
                        },
                        enabled = !isProcessing && joinId.isNotBlank()
                    ) {
                        Text("Rejoindre")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showJoinGroupDialog = false }) { Text("Annuler") }
                }
            )
        }
    }
}

@Composable
fun ConversationItem(conversation: Conversation, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = conversation.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    text = formatTimestamp(conversation.lastMessageAt),
                    fontSize = 12.sp, color = Color.Gray
                )
            }
            Text(
                text = conversation.lastMessage ?: "Pas de message",
                maxLines = 1, fontSize = 14.sp, color = Color.DarkGray
            )
        }
    }
}
