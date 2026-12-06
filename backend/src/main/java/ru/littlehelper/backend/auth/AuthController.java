package ru.littlehelper.backend.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Вход и регистрация")
public class AuthController {

	private final AuthService authService;
	private final PasswordResetService passwordReset;

	public AuthController(AuthService authService, PasswordResetService passwordReset) {
		this.authService = authService;
		this.passwordReset = passwordReset;
	}

	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Создать аккаунт ученика или репетитора",
			description = "Для возраста ниже порога из registration-policy нужен подтверждённый consentTicket. "
					+ "Если включено подтверждение почты пользователя, JWT выдаётся после проверки кода.")
	public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
		return authService.register(request);
	}

	@PostMapping("/verify-email")
	@Operation(summary = "Подтвердить почту кодом и получить JWT")
	public AuthResponse verifyEmail(@Valid @RequestBody VerificationRequest request) {
		return authService.confirmEmail(request.email(), request.code());
	}

	@PostMapping("/resend-verification")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Запросить новый код подтверждения с текущим паролем")
	public void resendVerification(@Valid @RequestBody LoginRequest request) {
		authService.resendVerification(request);
	}

	public record VerificationRequest(
			@Size(max = 100) String email,
			@NotBlank @Pattern(regexp = "^(?:[0-9]{6}|[A-Za-z0-9_-]{43})$",
					message = "Введите код подтверждения из письма") String code
	) {}

	@PostMapping("/login")
	@Operation(summary = "Войти и получить JWT")
	public AuthResponse login(@Valid @RequestBody LoginRequest request) {
		return authService.login(request);
	}

	@PostMapping("/request-password-reset")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Запросить код восстановления пароля",
			description = "Укажите email аккаунта. Код действует 10 минут. Для ребёнка письмо получает родитель. Наличие аккаунта по ответу определить нельзя.")
	public void requestPasswordReset(@Valid @RequestBody PasswordResetEmail request) {
		passwordReset.request(request.email());
	}

	@PostMapping("/reset-password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Установить новый пароль по коду из письма",
			description = "После смены пароля ранее выданные JWT перестают действовать.")
	public void resetPassword(@Valid @RequestBody PasswordResetRequest request) {
		passwordReset.reset(request.email(), request.code(), request.password());
	}

	public record PasswordResetEmail(@NotBlank(message = "Введите email") @Size(max = 100) String email) {}

	public record PasswordResetRequest(
			@NotBlank(message = "Введите email") @Size(max = 100) String email,
			@NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "Введите 6 цифр из письма") String code,
			@NotBlank(message = "Введите пароль")
			@Size(min = 8, max = 72, message = "Пароль: от 8 до 72 символов")
			@Pattern(regexp = RegisterRequest.PASSWORD_FORMAT, message = "В пароле нужны и буквы, и цифры") String password
	) {}
}
