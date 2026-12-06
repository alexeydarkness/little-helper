package ru.littlehelper.backend.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
		@NotBlank(message = "Введите email")
		@Schema(example = "tutor@demo.test")
		String email,

		@NotBlank(message = "Введите пароль")
		String password
) {
}
