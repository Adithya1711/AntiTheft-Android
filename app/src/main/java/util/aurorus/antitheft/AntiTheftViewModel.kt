package util.aurorus.antitheft

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AntiTheftUiState(
    val phoneNumber: String = "",
    val verificationState: VerificationState = VerificationState.NOT_STARTED
)

enum class VerificationState {
    NOT_STARTED,
    WAITING_FOR_SMS,
    VERIFIED
}

class AntiTheftViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("antitheft_prefs", Application.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(AntiTheftUiState())
    val uiState: StateFlow<AntiTheftUiState> = _uiState.asStateFlow()

    init {
        loadSavedState()
    }

    private fun loadSavedState() {
        val savedNumber = prefs.getString("authorized_number", null)
        val isVerified = prefs.getBoolean("is_verified", false)

        if (savedNumber != null && isVerified) {
            _uiState.value = AntiTheftUiState(
                phoneNumber = savedNumber,
                verificationState = VerificationState.VERIFIED
            )
        }
    }

    fun updatePhoneNumber(number: String) {
        _uiState.value = _uiState.value.copy(phoneNumber = number)
    }

    fun startVerification() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                verificationState = VerificationState.WAITING_FOR_SMS
            )

            // Save the pending number
            prefs.edit()
                .putString("pending_number", _uiState.value.phoneNumber)
                .apply()
        }
    }

    fun cancelVerification() {
        _uiState.value = _uiState.value.copy(
            verificationState = VerificationState.NOT_STARTED
        )

        prefs.edit()
            .remove("pending_number")
            .apply()
    }

    fun resetVerification() {
        _uiState.value = AntiTheftUiState()

        prefs.edit()
            .clear()
            .apply()
    }

    fun completeVerification() {
        prefs.edit()
            .putString("authorized_number", _uiState.value.phoneNumber)
            .putBoolean("is_verified", true)
            .remove("pending_number")
            .apply()

        _uiState.value = _uiState.value.copy(
            verificationState = VerificationState.VERIFIED
        )
    }
}