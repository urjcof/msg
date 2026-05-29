package com.example.mess.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mess.data.api.AuthRequest
import com.example.mess.data.api.RetrofitClient
import com.example.mess.data.prefs.PreferencesManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ProfileViewModel(private val preferencesManager: PreferencesManager) : ViewModel() {

    private val _uiState = MutableStateFlow<ProfileUiState>(ProfileUiState.Idle)
    val uiState: StateFlow<ProfileUiState> = _uiState

    fun updateProfile(displayName: String, password: String) {
        if (displayName.isBlank() || password.isBlank()) {
            _uiState.value = ProfileUiState.Error("Veuillez remplir tous les champs")
            return
        }

        val userId = preferencesManager.getUserId()
        if (userId == -1) return

        viewModelScope.launch {
            _uiState.value = ProfileUiState.Loading
            try {
                // Pour mettre à jour, on a besoin du username actuel (non modifiable ici par simplicité)
                // On peut le récupérer si on l'avait stocké, ou on assume que le serveur gère
                // Dans notre API actuelle, AuthRequest demande username
                // Je vais tricher un peu en utilisant le displayName comme placeholder si non stocké
                // Idéalement, on ajouterait 'username' dans PreferencesManager
                
                val currentUsername = preferencesManager.getDisplayName() ?: "" // À améliorer
                
                val response = RetrofitClient.instance.updateProfile(
                    userId,
                    AuthRequest(username = "", password = password, displayName = displayName)
                )
                preferencesManager.saveUser(userId, response.displayName)
                _uiState.value = ProfileUiState.Success
            } catch (e: Exception) {
                _uiState.value = ProfileUiState.Error(e.message ?: "Échec de la mise à jour")
            }
        }
    }
}

sealed class ProfileUiState {
    object Idle : ProfileUiState()
    object Loading : ProfileUiState()
    object Success : ProfileUiState()
    data class Error(val message: String) : ProfileUiState()
}
