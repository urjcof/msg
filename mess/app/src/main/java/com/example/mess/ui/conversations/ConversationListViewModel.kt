package com.example.mess.ui.conversations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mess.data.api.Conversation
import com.example.mess.data.api.ConversationCreateRequest
import com.example.mess.data.api.RetrofitClient
import com.example.mess.data.api.User
import com.example.mess.data.prefs.PreferencesManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ConversationListViewModel(private val preferencesManager: PreferencesManager) : ViewModel() {

    private val _uiState = MutableStateFlow<ConversationUiState>(ConversationUiState.Loading)
    val uiState: StateFlow<ConversationUiState> = _uiState

    private val _users = MutableStateFlow<List<User>>(emptyList())
    val users: StateFlow<List<User>> = _users

    private val _currentDisplayName = MutableStateFlow("")
    val currentDisplayName: StateFlow<String> = _currentDisplayName

    init {
        loadData()
    }

    fun loadData() {
        viewModelScope.launch {
            _uiState.value = ConversationUiState.Loading
            try {
                val userId = preferencesManager.getUserId()
                val displayName = preferencesManager.getDisplayName() ?: ""
                _currentDisplayName.value = displayName
                
                if (userId != -1) {
                    val conversations = RetrofitClient.instance.getConversations(userId)
                    _uiState.value = ConversationUiState.Success(conversations)
                    
                    _users.value = RetrofitClient.instance.getUsers().filter { it.id != userId }
                } else {
                    _uiState.value = ConversationUiState.Error("User session lost")
                }
            } catch (e: Exception) {
                _uiState.value = ConversationUiState.Error(e.message ?: "Failed to load conversations")
            }
        }
    }

    fun createGroup(name: String, onCreated: (Int, String) -> Unit) {
        viewModelScope.launch {
            try {
                val userId = preferencesManager.getUserId()
                if (userId != -1) {
                    val response = RetrofitClient.instance.createConversation(
                        ConversationCreateRequest(name = name, createdBy = userId)
                    )
                    onCreated(response.conversationId, name)
                }
            } catch (e: Exception) {
                // Handle error
            }
        }
    }

    fun logout(onLogout: () -> Unit) {
        preferencesManager.clear()
        onLogout()
    }
}

sealed class ConversationUiState {
    object Loading : ConversationUiState()
    data class Success(val conversations: List<Conversation>) : ConversationUiState()
    data class Error(val message: String) : ConversationUiState()
}
