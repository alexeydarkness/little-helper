package ru.littlehelper.backend.lesson;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import ru.littlehelper.backend.common.OpenApiConfig;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/lessons")
@Tag(name = "Расписание")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class LessonController {
    private final LessonService service;

    public LessonController(LessonService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Посмотреть свои занятия на выбранную дату")
    public List<LessonResponse> schedule(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Дата в формате ГГГГ-ММ-ДД", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.schedule(Long.valueOf(jwt.getSubject()), date);
    }

    @GetMapping("/week")
    @Operation(summary = "Посмотреть свои занятия за неделю с понедельника по воскресенье")
    public List<LessonResponse> week(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Любая дата нужной недели в формате ГГГГ-ММ-ДД", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.week(Long.valueOf(jwt.getSubject()), date);
    }

    @GetMapping("/students")
    @Operation(summary = "Получить список учеников для записи на занятие",
            description = "Список учеников репетитора с принятыми заявками и подтверждённой почтой.")
    public List<LessonService.Participant> students(@AuthenticationPrincipal Jwt jwt) {
        return service.students(Long.valueOf(jwt.getSubject()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Создать занятие",
            description = "Доступно после принятия заявки. При пересечении с другим занятием репетитора или ученика сервер возвращает 409.")
    public LessonResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody LessonRequest request) {
        return service.create(Long.valueOf(jwt.getSubject()), request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Изменить занятие, домашнее задание, оплату или оценки",
            description = "Доступно репетитору, которому принадлежит занятие. Ученик остаётся прежним.")
    public LessonResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                 @Valid @RequestBody LessonRequest request) {
        return service.update(Long.valueOf(jwt.getSubject()), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Удалить своё занятие")
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        service.delete(Long.valueOf(jwt.getSubject()), id);
    }
}
