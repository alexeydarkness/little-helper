package ru.littlehelper.backend.user;

import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import ru.littlehelper.backend.common.ApiException;

public record TutorQuestionnaire(
        @Size(max = 200, message = "Предметы: максимум 200 символов") String subjects,
        @PositiveOrZero(message = "Опыт не может быть отрицательным") Integer experienceYears,
        @PositiveOrZero(message = "Цена не может быть отрицательной") Integer lessonPrice
) {
    void applyTo(User user) {
        if (user.getRole() != Role.TUTOR) {
            throw ApiException.forbidden("Анкету может заполнять только репетитор");
        }
        String normalized = subjects == null ? "" : subjects.strip();
        if (normalized.isEmpty() && experienceYears == null && lessonPrice == null) {
            user.updateTutorQuestionnaire(null, null, null);
        } else if (normalized.isEmpty() || experienceYears == null || lessonPrice == null) {
            throw ApiException.badRequest("Укажите предметы, опыт и цену занятия");
        } else {
            user.updateTutorQuestionnaire(normalized, experienceYears, lessonPrice);
        }
    }
}
