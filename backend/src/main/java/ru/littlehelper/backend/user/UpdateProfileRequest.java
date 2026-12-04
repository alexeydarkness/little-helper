package ru.littlehelper.backend.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9_.]{3,30}$", message = "Никнейм: 3–30 символов, латиница, цифры, _ и .")
        String username,
        @NotBlank(message = "Введите email") String email,
        @NotBlank @Size(max = 100) String fullName,
        String phone,
        @Size(max = 400000, message = "Слишком большое фото") String avatarBase64,
        @Valid TutorQuestionnaire questionnaire,
        Boolean lookingForTutor,
        @Size(max = 72, message = "Слишком длинный пароль") String currentPassword
) {
}
