package ru.littlehelper.app.ui.auth

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.littlehelper.app.data.AppRepository

private val shortCode = Regex("[0-9]{6}")
private val legacyCode = Regex("[A-Za-z0-9_-]{43}")

data class VerifyEmailState(
    val email: String = "",
    val code: String = "",
    val loading: Boolean = false,
    val verified: Boolean = false,
    val error: String? = null,
)

class VerifyEmailViewModel(application: Application, savedState: SavedStateHandle) : AndroidViewModel(application) {
    private val repository = AppRepository.get(application)
    private val mutableState = MutableStateFlow(VerifyEmailState(email = savedState.get<String>("email").orEmpty()))
    val state = mutableState.asStateFlow()

    fun changeEmail(email: String) {
        mutableState.update { it.copy(email = email.take(100), error = null) }
    }

    fun changeCode(code: String) {
        mutableState.update { it.copy(code = code.take(100), error = null) }
    }

    fun submit() {
        val current = mutableState.value
        if (current.loading || current.verified) return
        val code = current.code.trim()
        val isShortCode = code.matches(shortCode)
        val error = when {
            !isShortCode && !code.matches(legacyCode) -> "Введите 6 цифр из письма"
            isShortCode && current.email.isBlank() -> "Укажите почту, на которую пришёл код"
            else -> null
        }
        if (error != null) {
            mutableState.update { it.copy(error = error) }
            return
        }
        mutableState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                repository.verifyEmail(current.email, code)
                mutableState.value = VerifyEmailState(verified = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.update { it.copy(loading = false, error = error.message ?: "Не удалось подтвердить почту") }
            }
        }
    }
}

@Composable
fun VerifyEmailScreen(
    onVerified: () -> Unit,
    onBack: () -> Unit,
    viewModel: VerifyEmailViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.verified) {
        if (state.verified) onVerified()
    }
    AuthScaffold(title = "Подтверждение почты") {
        Text("Введите 6 цифр из письма. Код действует 10 минут.")
        AuthTextField(
            value = state.email,
            onValueChange = viewModel::changeEmail,
            label = "Email",
            icon = Icons.Filled.Email,
            error = null,
            keyboardType = KeyboardType.Email,
        )
        AuthTextField(
            value = state.code,
            onValueChange = viewModel::changeCode,
            label = "Код из письма",
            icon = Icons.Filled.Lock,
            error = null,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        )
        AuthErrorText(state.error)
        AuthPrimaryButton(text = "Подтвердить", loading = state.loading, onClick = viewModel::submit)
        TextButton(onClick = onBack, enabled = !state.loading) { Text("К экрану входа") }
    }
}
