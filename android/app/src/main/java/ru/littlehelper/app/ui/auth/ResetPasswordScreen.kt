package ru.littlehelper.app.ui.auth

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.littlehelper.app.data.AppRepository

data class ResetPasswordState(
    val email: String = "",
    val code: String = "",
    val password: String = "",
    val repeatedPassword: String = "",
    val codeRequested: Boolean = false,
    val requestingCode: Boolean = false,
    val savingPassword: Boolean = false,
    val completed: Boolean = false,
    val error: String? = null,
) {
    val busy: Boolean get() = requestingCode || savingPassword
}

class ResetPasswordViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    private val repository = AppRepository.get(application)
    private val mutableState = MutableStateFlow(ResetPasswordState(
        email = savedState.get<String>("email").orEmpty(),
        codeRequested = savedState.get<Boolean>("codeRequested") == true,
        completed = savedState.get<Boolean>("completed") == true,
    ))
    val state = mutableState.asStateFlow()

    fun changeEmail(email: String) {
        val current = mutableState.value
        if (current.busy || current.completed || current.email == email) return
        savedState["email"] = email
        savedState["codeRequested"] = false
        mutableState.value = ResetPasswordState(email = email)
    }

    fun changeCode(code: String) = mutableState.update {
        if (it.busy) it else it.copy(code = code.filter { digit -> digit in '0'..'9' }.take(6), error = null)
    }

    fun changePassword(password: String) = mutableState.update {
        if (it.busy) it else it.copy(password = password, error = null)
    }

    fun repeatPassword(password: String) = mutableState.update {
        if (it.busy) it else it.copy(repeatedPassword = password, error = null)
    }

    fun requestCode() {
        val current = mutableState.value
        if (current.busy || current.completed) return
        val error = AuthValidation.email(current.email)
        if (error != null) {
            mutableState.update { it.copy(error = error) }
            return
        }

        mutableState.update { it.copy(requestingCode = true, error = null) }
        viewModelScope.launch {
            try {
                repository.requestPasswordReset(current.email)
                savedState["codeRequested"] = true
                mutableState.update { it.copy(codeRequested = true, requestingCode = false) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(requestingCode = false, error = error.message ?: "Не удалось запросить код")
                }
            }
        }
    }

    fun resetPassword() {
        val current = mutableState.value
        if (current.busy || current.completed || !current.codeRequested) return
        val error = when {
            current.code.length != 6 -> "Введите 6 цифр из письма"
            current.password.encodeToByteArray().size > 72 -> "Слишком длинный пароль"
            current.password != current.repeatedPassword -> "Пароли не совпадают"
            else -> AuthValidation.newPassword(current.password)
        }
        if (error != null) {
            mutableState.update { it.copy(error = error) }
            return
        }

        mutableState.update { it.copy(savingPassword = true, error = null) }
        viewModelScope.launch {
            try {
                repository.resetPassword(current.email, current.code, current.password)
                savedState["codeRequested"] = false
                savedState["completed"] = true
                mutableState.value = ResetPasswordState(completed = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(savingPassword = false, error = error.message ?: "Не удалось изменить пароль")
                }
            }
        }
    }
}

@Composable
fun ResetPasswordScreen(
    onBack: () -> Unit,
    onCompleted: () -> Unit,
    viewModel: ResetPasswordViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AuthScaffold(title = "Восстановление пароля") {
        if (state.completed) {
            Text("Пароль изменён. Войдите с новым паролем.")
            AuthPrimaryButton(text = "К экрану входа", loading = false, onClick = onCompleted)
        } else {
            AuthTextField(
                value = state.email,
                onValueChange = viewModel::changeEmail,
                label = "Email аккаунта",
                icon = Icons.Filled.Email,
                error = null,
                keyboardType = KeyboardType.Email,
            )
            Text("Для детского аккаунта укажите email ребёнка. Код придёт на почту родителя.")
            if (state.codeRequested) {
                Text("Если аккаунт с подтверждённой почтой найден, код отправлен. Он действует 10 минут.")
                AuthTextField(
                    value = state.code,
                    onValueChange = viewModel::changeCode,
                    label = "Код из письма",
                    icon = Icons.Filled.Lock,
                    error = null,
                    keyboardType = KeyboardType.Number,
                )
                AuthTextField(
                    value = state.password,
                    onValueChange = viewModel::changePassword,
                    label = "Новый пароль",
                    icon = Icons.Filled.Lock,
                    error = null,
                    keyboardType = KeyboardType.Password,
                    isPassword = true,
                )
                AuthTextField(
                    value = state.repeatedPassword,
                    onValueChange = viewModel::repeatPassword,
                    label = "Повторите пароль",
                    icon = Icons.Filled.Lock,
                    error = null,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                    isPassword = true,
                )
                AuthErrorText(state.error)
                AuthPrimaryButton(text = "Изменить пароль", loading = state.savingPassword, onClick = viewModel::resetPassword)
                TextButton(onClick = viewModel::requestCode, enabled = !state.busy) {
                    Text(if (state.requestingCode) "Запрашиваем код…" else "Запросить новый код")
                }
            } else {
                AuthErrorText(state.error)
                AuthPrimaryButton(text = "Отправить код", loading = state.requestingCode, onClick = viewModel::requestCode)
            }
            TextButton(onClick = onBack, enabled = !state.busy) { Text("К экрану входа") }
        }
    }
}
