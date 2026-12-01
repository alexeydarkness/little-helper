package ru.littlehelper.app.ui.auth

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.littlehelper.app.data.AppRepository

data class VerifyEmailState(
    val code: String = "",
    val loading: Boolean = false,
    val verified: Boolean = false,
    val error: String? = null,
)

class VerifyEmailViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AppRepository.get(application)
    private val mutableState = MutableStateFlow(VerifyEmailState())
    val state = mutableState.asStateFlow()

    fun changeCode(code: String) {
        mutableState.update { it.copy(code = code.take(100), error = null) }
    }

    fun submit() {
        val current = mutableState.value
        if (current.loading || current.verified) return
        if (!current.code.trim().matches(Regex("[A-Za-z0-9_-]{43}"))) {
            mutableState.update { it.copy(error = "Вставьте код подтверждения из письма") }
            return
        }
        mutableState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                repository.verifyEmail(current.code)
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
        Text("Вставьте код из письма Little Helper. Код действует один час.")
        AuthTextField(
            value = state.code,
            onValueChange = viewModel::changeCode,
            label = "Код из письма",
            icon = Icons.Filled.Email,
            error = state.error,
            imeAction = ImeAction.Done,
        )
        AuthPrimaryButton(text = "Подтвердить", loading = state.loading, onClick = viewModel::submit)
        TextButton(onClick = onBack, enabled = !state.loading) { Text("К экрану входа") }
    }
}
