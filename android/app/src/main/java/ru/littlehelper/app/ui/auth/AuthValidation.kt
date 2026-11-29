package ru.littlehelper.app.ui.auth

/** Проверки полей аккаунта. Каждая функция возвращает текст ошибки или null, если всё верно. */
object AuthValidation {
    const val EMAIL_EXAMPLE = "name@example.ru"
    const val PHONE_EXAMPLE = "+7 900 123-45-67"
    private const val EMAIL_ATOM = "[A-Za-z0-9!#\$%&'*+/=?^_`{|}~-]+"
    private val emailLocal = Regex(EMAIL_ATOM + "(?:\\." + EMAIL_ATOM + ")*")
    private val emailDomain = Regex(
        "(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+" +
            "(?:[A-Za-z]{2,63}|[Xx][Nn]--[A-Za-z0-9](?:[A-Za-z0-9-]{0,57}[A-Za-z0-9])?)",
    )
    private val usernameRegex = Regex("^[A-Za-z0-9_.]{3,30}$")
    private val phoneRegex = Regex("\\+?(?:[0-9]|\\([0-9]+\\))(?:[ -]*(?:[0-9]|\\([0-9]+\\)))*")

    const val MIN_PASSWORD_LENGTH = 8

    fun email(value: String): String? {
        val email = value.trim()
        val separator = email.indexOf('@')
        return when {
            email.isEmpty() -> "Введите email"
            email.length > 100 -> "Email: максимум 100 символов"
            separator !in 1..64 ||
                !emailLocal.matches(email.substring(0, separator)) ||
                !emailDomain.matches(email.substring(separator + 1)) -> "Введите email в формате $EMAIL_EXAMPLE"
            else -> null
        }
    }

    fun loginEmail(value: String): String? {
        val email = value.trim()
        return when {
            email.isEmpty() -> "Введите email"
            email.indexOf('@') <= 0 || email.endsWith('@') -> "Введите email в формате $EMAIL_EXAMPLE"
            else -> null
        }
    }

    /** Для входа достаточно, чтобы пароль был не пустым. */
    fun loginPassword(value: String): String? =
        if (value.isEmpty()) "Введите пароль" else null

    /** Для регистрации: минимум 8 символов, буквы и цифры. */
    fun newPassword(value: String): String? = when {
        value.length < MIN_PASSWORD_LENGTH -> "Минимум $MIN_PASSWORD_LENGTH символов"
        value.none { it.isDigit() } || value.none { it.isLetter() } -> "Нужны и буквы, и цифры"
        else -> null
    }

    fun username(value: String): String? = when {
        value.isBlank() -> "Введите никнейм"
        !usernameRegex.matches(value.trim()) -> "3–30 символов: латиница, цифры, _ и ."
        else -> null
    }

    fun fullName(value: String): String? = when {
        value.isBlank() -> "Введите имя"
        value.trim().length > 100 -> "Слишком длинное имя"
        else -> null
    }

    /** Телефон необязателен; если указан — от 10 до 15 цифр. */
    fun phone(value: String): String? {
        val phone = value.trim()
        if (phone.isEmpty()) return null
        val error = "Введите номер телефона: 10–15 цифр, например $PHONE_EXAMPLE"
        if (phone.length > 30 || !phoneRegex.matches(phone)) return error
        val digits = phone.filter { it in '0'..'9' }
        return if (digits.length in 10..15 && !(phone.startsWith("+") && digits.startsWith("0"))) null else error
    }
}
