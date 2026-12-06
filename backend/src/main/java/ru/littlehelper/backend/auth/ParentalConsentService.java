package ru.littlehelper.backend.auth;

import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import ru.littlehelper.backend.user.User;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.littlehelper.backend.common.ApiException;
import ru.littlehelper.backend.user.ContactFormat;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

@Service
class ParentalConsentService {
    static final String TOKEN_FORMAT = "[A-Za-z0-9_-]{43}";
    static final String NOTICE_VERSION = "parent-data-consent-v2";
    static final String NOTICE = "Я подтверждаю, что являюсь родителем (законным представителем) ребёнка и даю согласие "
            + "на обработку адреса электронной почты и других данных ребёнка в приложении «Little Helper» "
            + "для регистрации и работы приложения. Я ознакомлен(а) с политикой конфиденциальности.";
    private static final Duration LIFETIME = Duration.ofHours(24);
    private final SecureRandom random = new SecureRandom();
    private final ParentalConsentRepository requests;
    private final EmailCodeDelivery mail;
    private final int minimumUnassistedAge;
    private final String baseUrl;
    private final boolean dev;

    ParentalConsentService(ParentalConsentRepository requests, EmailCodeDelivery mail,
                           @Value("${app.parental-consent.minimum-unassisted-age}") int minimumUnassistedAge,
                           @Value("${app.parental-consent.base-url}") String baseUrl, Environment environment) {
        if (minimumUnassistedAge < 1 || minimumUnassistedAge > 120) {
            throw new IllegalArgumentException("Invalid parental consent age");
        }
        this.requests = requests;
        this.mail = mail;
        this.minimumUnassistedAge = minimumUnassistedAge;
        this.baseUrl = baseUrl;
        this.dev = environment.acceptsProfiles(Profiles.of("dev"));
    }

    static int registrationAge(LocalDate birthDate) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        int age = Period.between(birthDate, today).getYears();
        if (age < 1 || age > 120 || birthDate.isAfter(today)) throw ApiException.badRequest("Проверьте дату рождения");
        return age;
    }

    String passwordMailRecipient(User user) {
        LocalDate dob = user.getBirthDate();
        if (dob != null && Period.between(dob, LocalDate.now(ZoneOffset.UTC)).getYears() >= minimumUnassistedAge) {
            return user.getEmail();
        }
        return requests.findByUserId(user.getId()).map(ParentalConsent::parentEmail).orElse(user.getEmail());
    }

    int minimumUnassistedAge() {
        return minimumUnassistedAge;
    }

    @Transactional
    public String request(LocalDate birthDate, String childAddress, String parentAddress) {
        int age = registrationAge(birthDate);
        if (age >= minimumUnassistedAge) throw ApiException.badRequest("Для этого возраста согласие не требуется");
        String childEmail = ContactFormat.validatedEmail(childAddress);
        String parentEmail = ContactFormat.validatedEmail(parentAddress);
        if (childEmail.equals(parentEmail)) throw ApiException.badRequest("Укажите другой email родителя");
        String approvalPage = approvalPageUrl();
        mail.requireConfigured();

        Instant now = Instant.now();
        if (requests.existsByParentEmailAndExpiresAtAfter(parentEmail,
                now.plus(LIFETIME).minus(EmailCodeDelivery.RESEND_DELAY))) {
            throw ApiException.tooManyRequests("Новое письмо можно запросить через минуту");
        }
        String ticket = newToken();
        String approvalCode = newToken();
        requests.saveAndFlush(new ParentalConsent(age, birthDate, childHash(childEmail), parentEmail, ticketHash(ticket),
                approvalHash(approvalCode), NOTICE_VERSION, now.plus(LIFETIME)));
        mail.send(parentEmail, "Запрос на регистрацию в Little Helper",
                "Откройте " + approvalPage + " и введите email ребёнка и одноразовый код:\n\n"
                + approvalCode + "\n\n" + NOTICE
                + "\n\nКод действует 24 часа. Если вы не знаете, кто отправил запрос, проигнорируйте письмо.");
        return ticket;
    }

    @Transactional(readOnly = true)
    public boolean approved(String ticket) {
        return requests.findByTicketHash(ticketHash(ticket)).filter(c -> c.availableAt(Instant.now()))
                .orElseThrow(() -> ApiException.notFound("Запрос недействителен или просрочен")).approved();
    }

    @Transactional
    public void approve(String code, String childAddress) {
        String email = ContactFormat.validatedEmail(childAddress);
        Instant now = Instant.now();
        ParentalConsent request = requests.findByApprovalHash(approvalHash(code))
                .filter(c -> c.availableAt(now) && c.matchesChild(childHash(email)))
                .orElseThrow(() -> ApiException.badRequest("Код или email неверны либо срок запроса истёк"));
        request.approve(now);
    }

    ParentalConsent approvalForRegistration(LocalDate birthDate, String childEmail, String ticket) {
        int age = registrationAge(birthDate);
        if (age >= minimumUnassistedAge) return null;
        if (ticket == null) throw approvalRequired();
        Instant now = Instant.now();
        return requests.lockByTicketHash(ticketHash(ticket))
                .filter(c -> c.availableAt(now) && c.approved() && c.matchesRegistration(birthDate, childHash(childEmail)))
                .orElseThrow(ParentalConsentService::approvalRequired);
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1H")
    @Transactional
    public void deleteExpiredRequests() {
        requests.deleteExpiredRequests(Instant.now());
    }

    private String approvalPageUrl() {
        try {
            URI origin = URI.create(baseUrl);
            if (origin.getHost() != null && origin.getRawQuery() == null && origin.getRawFragment() == null
                    && origin.getRawUserInfo() == null
                    && ("https".equals(origin.getScheme()) || dev && "http".equals(origin.getScheme()))) {
                return baseUrl.replaceFirst("/+$", "") + "/api/v1/auth/parental-consent/approve";
            }
        } catch (IllegalArgumentException ignored) {
            // Report the same configuration error for empty and malformed URLs.
        }
        throw ApiException.unavailable("Подтверждение родителем пока недоступно");
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String childHash(String email) {
        return mail.hash("parental-consent-child", "", email);
    }

    private String ticketHash(String ticket) {
        return mail.hash("parental-consent-ticket", "", ticket);
    }

    private String approvalHash(String code) {
        return mail.hash("parental-consent-approval", "", code);
    }

    private static ApiException approvalRequired() {
        return ApiException.forbidden("Перед регистрацией нужно получить подтверждение родителя");
    }
}
