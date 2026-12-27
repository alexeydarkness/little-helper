package ru.littlehelper.app.ui.auth

import java.time.LocalDate
import java.time.Period
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.littlehelper.app.data.ApiFailure
import ru.littlehelper.app.data.AppRepository

/** Роль пользователя. На сервер уйдёт как STUDENT / TUTOR. */
enum class Role(val title: String) {
    STUDENT("Ученик"),
    TUTOR("Репетитор"),
}

/** Поля формы — по ним храним ошибки. */
enum class RegisterField { USERNAME, FULL_NAME, PHONE, EMAIL, PASSWORD, BIRTH_DATE, PERSONAL_CONSENT, PARENT_EMAIL }

data class RegisterUiState(
    val username: String = "",
    val fullName: String = "",
    val phone: String = "",
    val role: Role = Role.STUDENT,
    val email: String = "",
    val password: String = "",
    val birthDate: String = "",
    val personalConsent: Boolean = false,
    val parentEmail: String = "",
    val minimumUnassistedAge: Int? = null,
    val consentTicket: String? = null,
    val consentApproved: Boolean = false,
    val errors: Map<RegisterField, String> = emptyMap(),
    val formError: String? = null,
    val loading: Boolean = false,
    val success: Boolean = false,
    val verificationEmail: String? = null,
) {
    val parsedBirthDate: LocalDate? get() = runCatching { LocalDate.parse(birthDate, birthDateFormat) }.getOrNull()
    val declaredAge: Int? get() = parsedBirthDate?.let { Period.between(it, LocalDate.now(ZoneOffset.UTC)).years }
        ?.takeIf { it in 1..120 }

    companion object {
        val birthDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
    }
    val needsParentalConsent: Boolean
        get() = declaredAge?.let { age -> minimumUnassistedAge?.let { age < it } } == true
    val canEnterAccountDetails: Boolean
        get() = declaredAge != null && minimumUnassistedAge != null && (!needsParentalConsent || consentApproved)
}

class RegisterViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    private val repository = AppRepository.get(application)
    private var policyRetry: Job? = null

    private val _state = MutableStateFlow(RegisterUiState(
        birthDate = savedState.get<String>("registrationBirthDate").orEmpty(),
        email = savedState.get<String>("registrationEmail").orEmpty(),
        consentTicket = savedState.get<String>("consentTicket"),
        consentApproved = savedState.get<Boolean>("consentApproved") == true,
    ))
    val state: StateFlow<RegisterUiState> = _state.asStateFlow()

    init { loadPolicy() }

    fun onChange(field: RegisterField, value: String) {
        val current = _state.value
        if (current.loading && current.minimumUnassistedAge != null) return
        val cleared = current.copy(
            errors = current.errors - field,
            formError = current.formError.takeIf { current.minimumUnassistedAge == null },
        )
        _state.value = when (field) {
            RegisterField.USERNAME -> cleared.copy(username = value)
            RegisterField.FULL_NAME -> cleared.copy(fullName = value)
            RegisterField.PHONE -> cleared.copy(phone = value)
            RegisterField.EMAIL -> {
                if (current.email == value) return
                savedState["registrationEmail"] = value
                withoutConsent(cleared.copy(email = value))
            }
            RegisterField.PASSWORD -> cleared.copy(password = value)
            RegisterField.PERSONAL_CONSENT -> cleared.copy(personalConsent = value.toBoolean())
            RegisterField.BIRTH_DATE -> {
                val date = value.take(10)
                if (current.birthDate == date) return
                savedState["registrationBirthDate"] = date
                withoutConsent(cleared.copy(birthDate = date))
            }
            RegisterField.PARENT_EMAIL -> cleared.copy(parentEmail = value)
        }
    }

    fun onRoleChange(role: Role) = _state.update { if (it.loading) it else it.copy(role = role) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        if (s.minimumUnassistedAge == null) {
            policyRetry?.cancel()
            loadPolicy()
            return
        }
        val date = s.parsedBirthDate
        if (date == null || s.declaredAge == null) {
            _state.update { it.copy(errors = it.errors + (RegisterField.BIRTH_DATE to "Введите дату в формате ДД.ММ.ГГГГ. Допустимый возраст от 1 до 120 лет")) }
            return
        }
        when {
            s.canEnterAccountDetails -> register(s, date)
            s.consentTicket == null -> requestConsent(s, date)
            else -> checkConsent(s.consentTicket)
        }
    }

    fun resetConsent() {
        val current = _state.value
        if (!current.loading) _state.value = withoutConsent(current.copy(formError = null))
    }

    private fun loadPolicy(retryOnce: Boolean = true): Unit = runRequest {
        val age = try {
            repository.minimumUnassistedRegistrationAge()
        } catch (error: ApiFailure) {
            if (retryOnce && error.retryable) {
                policyRetry = viewModelScope.launch {
                    delay(3_000)
                    loadPolicy(retryOnce = false)
                }
            }
            throw error
        }
        _state.update { it.copy(minimumUnassistedAge = age) }
    }

    private fun requestConsent(s: RegisterUiState, date: LocalDate) {
        val errors = buildMap {
            AuthValidation.email(s.email)?.let { put(RegisterField.EMAIL, it) }
            val parentError = AuthValidation.email(s.parentEmail) ?: "Укажите другой email родителя".takeIf {
                s.parentEmail.trim().equals(s.email.trim(), ignoreCase = true)
            }
            parentError?.let { put(RegisterField.PARENT_EMAIL, it) }
        }
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors) }
            return
        }
        runRequest {
            val ticket = repository.requestParentalConsent(date.toString(), s.email, s.parentEmail)
            savedState["consentTicket"] = ticket
            _state.update { it.copy(consentTicket = ticket, parentEmail = "") }
        }
    }

    private fun checkConsent(ticket: String) = runRequest(clearConsentOn = 404) {
        if (repository.parentalConsentApproved(ticket)) {
            savedState["consentApproved"] = true
            _state.update { it.copy(consentApproved = true) }
        } else {
            _state.update { it.copy(formError = "Подтверждение пока не получено. Проверьте ещё раз после ответа родителя.") }
        }
    }

    private fun register(s: RegisterUiState, date: LocalDate) {
        val errors = buildMap {
            if (!s.needsParentalConsent && !s.personalConsent) put(RegisterField.PERSONAL_CONSENT, "Подтвердите согласие")
            AuthValidation.username(s.username)?.let { put(RegisterField.USERNAME, it) }
            AuthValidation.fullName(s.fullName)?.let { put(RegisterField.FULL_NAME, it) }
            AuthValidation.phone(s.phone)?.let { put(RegisterField.PHONE, it) }
            AuthValidation.email(s.email)?.let { put(RegisterField.EMAIL, it) }
            AuthValidation.newPassword(s.password)?.let { put(RegisterField.PASSWORD, it) }
        }
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors) }
            return
        }

        runRequest(clearConsentOn = 403) {
            val loggedIn = repository.register(s.username, s.fullName, s.phone, s.role.name, s.email, s.password, date.toString(), s.personalConsent,
                s.consentTicket.takeIf { s.needsParentalConsent })
            _state.value = withoutConsent(_state.value).copy(
                success = loggedIn,
                verificationEmail = s.email.takeUnless { loggedIn },
                password = "",
            )
        }
    }

    private fun withoutConsent(state: RegisterUiState): RegisterUiState {
        savedState.remove<String>("consentTicket")
        savedState.remove<Boolean>("consentApproved")
        return state.copy(personalConsent = false, consentTicket = null, consentApproved = false)
    }

    private fun runRequest(clearConsentOn: Int? = null, action: suspend () -> Unit) {
        _state.update { it.copy(loading = true, formError = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val current = _state.value
                val reset = if (clearConsentOn != null && error is ApiFailure && error.status == clearConsentOn) {
                    withoutConsent(current)
                } else current
                _state.value = reset.copy(formError = error.message ?: "Не удалось продолжить регистрацию")
            } finally {
                _state.update { it.copy(loading = false) }
            }
        }
    }
}
