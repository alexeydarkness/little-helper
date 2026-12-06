package ru.littlehelper.backend.auth;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import ru.littlehelper.backend.common.ApiException;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Родительское подтверждение")
class ParentalConsentController {
    private static final String FORM = """
            <p>Введите email ребёнка и одноразовый код из письма.</p>
            <form method="post">
              <p><label>Email ребёнка <input name="childEmail" type="email" required maxlength="100"></label></p>
              <p><label>Код из письма <input name="code" required maxlength="43" autocomplete="one-time-code"></label></p>
              <p><label><input name="accepted" type="checkbox" value="true" required> %s</label></p>
              <button type="submit">Подтвердить регистрацию</button>
            </form>
            """.formatted(ParentalConsentService.NOTICE);
    private final ParentalConsentService consent;

    ParentalConsentController(ParentalConsentService consent) {
        this.consent = consent;
    }

    @GetMapping("/registration-policy")
    @Operation(summary = "Узнать возраст, с которого разрешена самостоятельная регистрация")
    RegistrationPolicy policy() {
        return new RegistrationPolicy(consent.minimumUnassistedAge());
    }

    @PostMapping("/parental-consent/requests")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Отправить запрос на email родителя",
            description = "Вернувшийся ticket используется для проверки статуса и завершения регистрации.")
    ConsentTicket request(@Valid @RequestBody ConsentRequest request) {
        return new ConsentTicket(consent.request(request.birthDate(), request.childEmail(), request.parentEmail()));
    }

    @PostMapping("/parental-consent/status")
    @Operation(summary = "Проверить, подтвердил ли родитель регистрацию")
    ConsentStatus status(@Valid @RequestBody ConsentTicket request) {
        return new ConsentStatus(consent.approved(request.ticket()));
    }

    @Hidden
    @GetMapping(value = "/parental-consent/approve", produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> form() {
        return page(HttpStatus.OK, FORM);
    }

    @Hidden
    @PostMapping(value = "/parental-consent/approve", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> approve(@RequestParam(defaultValue = "") String code,
                                   @RequestParam(defaultValue = "") String childEmail,
                                   @RequestParam(defaultValue = "false") boolean accepted) {
        try {
            if (!accepted) throw ApiException.badRequest("Отметьте согласие на регистрацию");
            if (!code.trim().matches(ParentalConsentService.TOKEN_FORMAT)) {
                throw ApiException.badRequest("Введите код из письма");
            }
            consent.approve(code.trim(), childEmail);
            return page(HttpStatus.OK, "<p>Регистрация подтверждена. Теперь её можно завершить в приложении Little Helper.</p>");
        } catch (ApiException error) {
            return page(error.getStatus(), "<p role=\"alert\">" + HtmlUtils.htmlEscape(error.getMessage()) + "</p>" + FORM);
        }
    }

    private ResponseEntity<String> page(HttpStatus status, String body) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .header("Content-Security-Policy", "default-src 'none'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'")
                .header("Referrer-Policy", "no-referrer")
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .body("""
                      <!doctype html>
                      <html lang="ru"><head><meta charset="utf-8">
                      <meta name="viewport" content="width=device-width, initial-scale=1">
                      <title>Подтверждение регистрации Little Helper</title></head>
                      <body><main><h1>Подтверждение регистрации Little Helper</h1>%s</main></body></html>
                      """.formatted(body));
    }

    record RegistrationPolicy(int minimumUnassistedAge) {}
    record ConsentRequest(@NotNull LocalDate birthDate,
                          @NotBlank @Size(max = 100) String childEmail,
                          @NotBlank @Size(max = 100) String parentEmail) {}
    record ConsentTicket(@NotBlank @Pattern(regexp = ParentalConsentService.TOKEN_FORMAT) String ticket) {}
    record ConsentStatus(boolean approved) {}
}
