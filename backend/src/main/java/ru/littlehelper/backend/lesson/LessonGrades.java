package ru.littlehelper.backend.lesson;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record LessonGrades(@Min(1) @Max(5) Integer lesson, @Min(1) @Max(5) Integer homework) {
}
