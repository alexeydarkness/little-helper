package ru.littlehelper.backend.auth;

import java.time.LocalDate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import ru.littlehelper.backend.user.Role;

public record RegisterRequest(
		@NotBlank(message = "Введите никнейм")
		@Pattern(regexp = "^[A-Za-z0-9_.]{3,30}$", message = "Никнейм: 3–30 символов, латиница, цифры, _ и .")
		String username,

		@NotBlank(message = "Введите имя")
		@Size(max = 100, message = "Слишком длинное имя")
		String fullName,

		String phone,

		@NotNull(message = "Выберите роль")
		Role role,

		@NotBlank(message = "Введите email")
		String email,

		@NotBlank(message = "Введите пароль")
		@Size(min = 8, message = "Пароль: минимум 8 символов")
		@Pattern(regexp = RegisterRequest.PASSWORD_FORMAT, message = "В пароле нужны и буквы, и цифры")
		String password,

		@NotNull(message = "Укажите дату рождения")
		LocalDate birthDate,

		Boolean personalDataConsent,

		@Pattern(regexp = ParentalConsentService.TOKEN_FORMAT, message = "Запрос подтверждения недействителен")
		String consentTicket
) {
	public static final String PASSWORD_FORMAT = "^(?=.*\\p{L})(?=.*\\d).*$";
}
