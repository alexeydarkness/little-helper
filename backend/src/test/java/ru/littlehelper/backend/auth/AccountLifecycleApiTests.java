package ru.littlehelper.backend.auth;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ru.littlehelper.backend.user.Role;
import ru.littlehelper.backend.user.User;
import ru.littlehelper.backend.user.UserRepository;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.mockito.Mockito.clearInvocations;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.email-verification.enabled=true", "app.email-verification.from=sender@example.com",
        "app.parental-consent.minimum-unassisted-age=18", "app.parental-consent.base-url=https://demo.example.com",
        "spring.mail.host=smtp.example.com",
        "spring.datasource.url=jdbc:h2:mem:account_lifecycle;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class AccountLifecycleApiTests {
    private static final String PASSWORD = "TestPass123";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService jwtService;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcTemplate database;
    @Autowired ParentalConsentService parentalConsent;
    @MockitoBean JavaMailSender mail;

    @Test
    void parentApprovalIsRequiredBeforeAccountCreationAndKeptAfterRegistration() throws Exception {
        String child = "consent-child@example.com";
        String parent = "consent-parent@example.com";
        mvc.perform(get("/api/v1/auth/registration-policy")).andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumUnassistedAge").value(18));
        mvc.perform(registerMinor(child, 17, null)).andExpect(status().isForbidden());
        assertThat(users.existsByEmail(child)).isFalse();
        mvc.perform(askParent(child, child)).andExpect(status().isBadRequest());

        String response = mvc.perform(askParent(child, parent)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String ticket = JsonPath.read(response, "$.ticket");
        var mailCapture = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(mailCapture.capture());
        assertThat(mailCapture.getValue().getTo()).containsExactly(parent);
        String[] parts = mailCapture.getValue().getText().split("\n\n");
        assertThat(parts[0]).contains("https://demo.example.com/api/v1/auth/parental-consent/approve");
        String code = parts[1];
        assertThat(code).matches(ParentalConsentService.TOKEN_FORMAT).isNotEqualTo(ticket);
        mvc.perform(askParent(child, parent)).andExpect(status().isTooManyRequests());
        mvc.perform(statusOfConsent(ticket)).andExpect(status().isOk()).andExpect(jsonPath("$.approved").value(false));
        mvc.perform(registerMinor(child, 17, ticket)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/auth/parental-consent/approve"))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
        mvc.perform(parentApproval(code, child, false)).andExpect(status().isBadRequest());
        mvc.perform(parentApproval(code, "other-child@example.com", true)).andExpect(status().isBadRequest());
        mvc.perform(statusOfConsent(ticket)).andExpect(jsonPath("$.approved").value(false));

        mvc.perform(parentApproval(code, child, true)).andExpect(status().isOk());
        mvc.perform(parentApproval(code, child, true)).andExpect(status().isBadRequest());
        mvc.perform(statusOfConsent(ticket)).andExpect(jsonPath("$.approved").value(true));
        mvc.perform(registerMinor(child, 16, ticket)).andExpect(status().isForbidden());
        mvc.perform(registerMinor("other-child@example.com", 17, ticket)).andExpect(status().isForbidden());

        mvc.perform(registerMinor(child, 17, ticket)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").doesNotExist());
        mvc.perform(login(child, PASSWORD)).andExpect(status().isForbidden());
        mvc.perform(statusOfConsent(ticket)).andExpect(status().isNotFound());
        Long childId = users.findByEmail(child).orElseThrow().getId();
        assertThat(database.queryForObject("""
                SELECT count(*) FROM parental_consents
                WHERE user_id = ? AND parent_email = ? AND approved_at IS NOT NULL
                    AND notice_version = ? AND approval_hash IS NULL
                """, Integer.class, childId, parent, ParentalConsentService.NOTICE_VERSION)).isEqualTo(1);
        assertThat(database.queryForObject("SELECT registration_age FROM users WHERE id = ?", Integer.class, childId))
                .isEqualTo(17);
        database.update("UPDATE users SET email_verified = TRUE WHERE id = ?", childId);
        clearInvocations(mail);
        mvc.perform(requestReset(child)).andExpect(status().isNoContent());
        String resetCode = resetCodeFromMail(parent);
        String bearer = "Bearer " + jwtService.createToken(users.findById(childId).orElseThrow());
        mvc.perform(changePassword(bearer, "WrongPassword")).andExpect(status().isBadRequest());
        clearInvocations(mail);
        mvc.perform(changePassword(bearer, PASSWORD)).andExpect(status().isNoContent());
        var notification = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, timeout(5000)).send(notification.capture());
        assertThat(notification.getValue().getTo()).containsExactly(parent);
        assertThat(notification.getValue().getSubject()).contains("изменён");
        mvc.perform(resetPassword(child, resetCode)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/users/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        mvc.perform(login(child, "ChangedPass123")).andExpect(status().isOk());

        database.update("UPDATE users SET birth_date = ? WHERE id = ?", birthDate(18), childId);
        clearInvocations(mail);
        mvc.perform(requestReset(child)).andExpect(status().isNoContent());
        mvc.perform(resetPassword(child, resetCodeFromMail(child))).andExpect(status().isNoContent());
    }

    @Test
    void adultMustConsentAndReceivesPasswordChangeNotice() throws Exception {
        String email = "adult-consent@example.com";
        String body = registration("adult_consent", email);
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("true", "false"))).andExpect(status().isBadRequest());
        assertThat(users.existsByEmail(email)).isFalse();
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isCreated());
        assertThat(database.queryForObject("""
                SELECT count(*) FROM users WHERE email = ? AND personal_consent_at IS NOT NULL
                  AND personal_consent_version = 'personal-data-consent-v1'
                """, Integer.class, email)).isEqualTo(1);
        var verification = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(verification.capture());
        var login = mvc.perform(verifyCode(email, verification.getValue().getText().split("\n\n")[1]))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        clearInvocations(mail);
        mvc.perform(changePassword("Bearer " + JsonPath.read(login, "$.token"), PASSWORD)).andExpect(status().isNoContent());
        var notice = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, timeout(5000)).send(notice.capture());
        assertThat(notice.getValue().getTo()).containsExactly(email);
        assertThat(notice.getValue().getSubject()).contains("изменён");
    }

    @Test
    void expiredRequestsCannotApproveOrRegisterAndAreRemoved() throws Exception {
        String child = "expired-child@example.com";
        String parent = "expired-parent@example.com";
        String response = mvc.perform(askParent(child, parent)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String ticket = JsonPath.read(response, "$.ticket");
        var capture = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(capture.capture());
        String code = capture.getValue().getText().split("\n\n")[1];

        database.update("UPDATE parental_consents SET expires_at = ? WHERE parent_email = ?",
                OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1), parent);
        mvc.perform(parentApproval(code, child, true)).andExpect(status().isBadRequest());
        mvc.perform(statusOfConsent(ticket)).andExpect(status().isNotFound());
        mvc.perform(registerMinor(child, 17, ticket)).andExpect(status().isForbidden());
        parentalConsent.deleteExpiredRequests();
        assertThat(database.queryForObject("SELECT count(*) FROM parental_consents WHERE parent_email = ?", Integer.class, parent))
                .isZero();
    }

    private MockHttpServletRequestBuilder askParent(String child, String parent) {
        return post("/api/v1/auth/parental-consent/requests").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"birthDate":"%s","childEmail":"%s","parentEmail":"%s"}
                        """.formatted(birthDate(17), child, parent));
    }

    private MockHttpServletRequestBuilder statusOfConsent(String ticket) {
        return post("/api/v1/auth/parental-consent/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"ticket\":\"%s\"}".formatted(ticket));
    }

    private MockHttpServletRequestBuilder parentApproval(String code, String child, boolean accepted) {
        return post("/api/v1/auth/parental-consent/approve").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("code", code).param("childEmail", child).param("accepted", Boolean.toString(accepted));
    }

    private java.time.LocalDate birthDate(int age) {
        return java.time.LocalDate.now(ZoneOffset.UTC).minusYears(age).minusDays(1);
    }

    private MockHttpServletRequestBuilder registerMinor(String child, int age, String ticket) {
        String ticketJson = ticket == null ? "null" : "\"" + ticket + "\"";
        return post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"minor_test","fullName":"Test User","role":"STUDENT","email":"%s","password":"%s",
                 "birthDate":"%s","consentTicket":%s}
                """.formatted(child, PASSWORD, birthDate(age), ticketJson));
    }

    @Test
    void requiresEmailConfirmationAndConsumesTheCodeOnce() throws Exception {
        String email = "verify@example.com";
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registration("verify_account", email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.user.emailVerified").value(false));

        String credentials = """
                {"email":"verify@example.com","password":"TestPass123"}
                """;
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/resend-verification").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials)).andExpect(status().isConflict());

        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(message.capture());
        assertThat(message.getValue().getTo()).containsExactly(email);
        String code = message.getValue().getText().split("\n\n")[1];
        assertThat(code).matches("[0-9]{6}");
        User pending = users.findByEmail(email).orElseThrow();
        assertThat(Duration.between(pending.getVerificationSentAt(), pending.getVerificationExpiresAt()))
                .isEqualTo(Duration.ofMinutes(10));
        mvc.perform(verifyCode("different@example.com", code)).andExpect(status().isBadRequest());
        String response = mvc.perform(verifyCode(email, code)).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.emailVerified").value(true)).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(response, "$.token");
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mvc.perform(verifyCode(email, code)).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsExpiredCodesAndBlocksCorrectCodeAfterFiveIncorrectAttemptsUntilResend() throws Exception {
        String email = "limited@example.com";
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registration("limited_account", email))).andExpect(status().isCreated());
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(message.capture());
        String code = message.getValue().getText().split("\n\n")[1];
        String incorrect = code.equals("000000") ? "000001" : "000000";
        for (int attempt = 1; attempt < 5; attempt++) {
            mvc.perform(verifyCode(email, incorrect)).andExpect(status().isBadRequest());
        }
        mvc.perform(verifyCode(email, incorrect)).andExpect(status().isTooManyRequests());
        mvc.perform(verifyCode(email, code)).andExpect(status().isTooManyRequests());
        assertThat(users.findByEmail(email).orElseThrow().getVerificationAttempts()).isEqualTo(5);

        var now = OffsetDateTime.now(ZoneOffset.UTC);
        database.update("UPDATE users SET verification_sent_at = ?, verification_expires_at = ? WHERE email = ?",
                now.minusMinutes(11), now.minusMinutes(1), email);
        mvc.perform(verifyCode(email, code)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/resend-verification").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"limited@example.com\",\"password\":\"TestPass123\"}"))
                .andExpect(status().isNoContent());

        var messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, times(2)).send(messages.capture());
        String newCode = messages.getAllValues().getLast().getText().split("\n\n")[1];
        assertThat(newCode).matches("[0-9]{6}").isNotEqualTo(code);
        assertThat(users.findByEmail(email).orElseThrow().getVerificationAttempts()).isZero();
        mvc.perform(verifyCode(email, code)).andExpect(status().isBadRequest());
        mvc.perform(verifyCode(email, newCode)).andExpect(status().isOk());
    }

    @Test
    void stillAcceptsAValidPreviouslyIssuedCodeWithoutEmail() throws Exception {
        String email = "legacy-code@example.com";
        users.saveAndFlush(new User("legacy_code", email, "unused", "Legacy", null, Role.STUDENT));
        String oldCode = "Z".repeat(43);
        database.update("UPDATE users SET email_verified = FALSE, verification_token_hash = ?, verification_expires_at = ? WHERE email = ?",
                EmailVerification.legacyHash(oldCode), OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(20), email);

        mvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}".formatted(oldCode)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.emailVerified").value(true));
    }

    @Test
    void leavesRegistrationRetryableWhenMailFails() throws Exception {
        doThrow(new MailSendException("SMTP unavailable")).when(mail).send(any(SimpleMailMessage.class));
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registration("mail_failure", "mail-failure@example.com")))
                .andExpect(status().isServiceUnavailable());
        assertThat(users.findByEmail("mail-failure@example.com")).isEmpty();
    }

    @Test
    void resetsPasswordOnceAndRevokesExistingSessions() throws Exception {
        String email = "password-reset@example.com";
        User user = users.saveAndFlush(new User("password_reset", email, passwords.encode(PASSWORD),
                "Test User", null, Role.STUDENT));
        String oldToken = jwtService.createToken(user);
        Instant now = Instant.now();
        var oldClaims = JwtClaimsSet.builder().subject(user.getId().toString()).issuedAt(now)
                .expiresAt(now.plusSeconds(600)).claim("role", user.getRole().name()).build();
        String legacyToken = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), oldClaims))
                .getTokenValue();
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + legacyToken))
                .andExpect(status().isOk());

        mvc.perform(requestReset("missing-account@example.com")).andExpect(status().isNoContent());
        mvc.perform(requestReset(email.toUpperCase(Locale.ROOT))).andExpect(status().isNoContent());
        String code = resetCodeFromMail(email);
        String hash = users.findByEmail(email).orElseThrow().getPasswordResetHash();
        assertThat(hash).hasSize(64).isNotEqualTo(code);
        mvc.perform(requestReset(email)).andExpect(status().isNoContent());
        assertThat(users.findByEmail(email).orElseThrow().getPasswordResetHash()).isEqualTo(hash);

        mvc.perform(resetPassword("missing-account@example.com", code)).andExpect(status().isBadRequest());
        mvc.perform(resetPassword(email, code)).andExpect(status().isNoContent());
        mvc.perform(resetPassword(email, code)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + legacyToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(login(email, PASSWORD)).andExpect(status().isUnauthorized());
        String login = mvc.perform(login(email, "NewPassword123")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + JsonPath.read(login, "$.token")))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsExpiredResetCodesAndLimitsIncorrectAttemptsPerCode() throws Exception {
        String email = "reset-limit@example.com";
        users.saveAndFlush(new User("reset_limit", email, passwords.encode(PASSWORD), "Test User", null, Role.STUDENT));
        mvc.perform(requestReset(email)).andExpect(status().isNoContent());
        String code = resetCodeFromMail(email);
        OffsetDateTime originalExpiry = database.queryForObject("SELECT password_reset_expires_at FROM users WHERE email = ?",
                OffsetDateTime.class, email);
        database.update("UPDATE users SET password_reset_expires_at = ? WHERE email = ?",
                OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1), email);
        mvc.perform(resetPassword(email, code)).andExpect(status().isBadRequest());
        assertThat(users.findByEmail(email).orElseThrow().getPasswordResetAttempts()).isZero();

        database.update("UPDATE users SET password_reset_expires_at = ? WHERE email = ?", originalExpiry, email);
        String incorrect = code.equals("000000") ? "000001" : "000000";
        for (int attempt = 0; attempt < 5; attempt++) {
            mvc.perform(resetPassword(email, incorrect)).andExpect(status().isBadRequest());
        }
        mvc.perform(resetPassword(email, code)).andExpect(status().isBadRequest());
        assertThat(users.findByEmail(email).orElseThrow().getPasswordResetAttempts()).isEqualTo(5);
        mvc.perform(login(email, PASSWORD)).andExpect(status().isOk());
    }

    @Test
    void doesNotIssueRecoveryCodesForUnverifiedAddresses() throws Exception {
        String email = "unverified-reset@example.com";
        User user = new User("unverified_reset", email, passwords.encode(PASSWORD), "Test User", null, Role.STUDENT);
        Instant now = Instant.now();
        user.requireEmailVerification("pending", now, now.plusSeconds(600));
        users.saveAndFlush(user);
        mvc.perform(requestReset(email)).andExpect(status().isNoContent());
        assertThat(users.findByEmail(email).orElseThrow().getPasswordResetHash()).isNull();
        mvc.perform(resetPassword(email, "123456")).andExpect(status().isBadRequest());
    }

    @Test
    void deletesOnlyTheRequestedAccountAndRevokesItsToken() throws Exception {
        User student = users.saveAndFlush(new User("delete_student", "delete-student@example.com",
                passwords.encode(PASSWORD), "Student", null, Role.STUDENT));
        User tutor = users.saveAndFlush(new User("delete_tutor", "delete-tutor@example.com",
                passwords.encode(PASSWORD), "Tutor", null, Role.TUTOR));
        Long id = student.getId();
        database.update("INSERT INTO learning_connections(tutor_id, student_id, requested_by_tutor, status) " +
                "VALUES (?, ?, TRUE, 'ACCEPTED')", tutor.getId(), id);
        database.update("INSERT INTO lessons(tutor_id, student_id, subject, lesson_date, start_time, end_time) " +
                "VALUES (?, ?, 'Math', DATE '2030-01-01', TIME '11:00:00', TIME '12:00:00')", tutor.getId(), id);
        database.update("INSERT INTO shop_purchases(user_id, item_id, price_paid, purchased_at) " +
                "VALUES (?, 'frame_gold', 500, CURRENT_TIMESTAMP)", id);

        String bearer = "Bearer " + jwtService.createToken(student);
        mvc.perform(delete("/api/v1/users/me").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
        assertThat(users.existsById(id)).isTrue();
        mvc.perform(delete("/api/v1/users/me").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"TestPass123\"}"))
                .andExpect(status().isNoContent());

        assertThat(users.existsById(id)).isFalse();
        assertThat(users.existsById(tutor.getId())).isTrue();
        assertThat(database.queryForObject("SELECT COUNT(*) FROM lessons WHERE student_id = ?", Integer.class, id)).isZero();
        assertThat(database.queryForObject("SELECT COUNT(*) FROM learning_connections WHERE student_id = ?", Integer.class, id)).isZero();
        assertThat(database.queryForObject("SELECT COUNT(*) FROM shop_purchases WHERE user_id = ?", Integer.class, id)).isZero();
        mvc.perform(get("/api/v1/users/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder verifyCode(String email, String code) {
        return post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"code\":\"%s\"}".formatted(email, code));
    }

    private MockHttpServletRequestBuilder changePassword(String bearer, String current) {
        return put("/api/v1/users/me/password").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"currentPassword":"%s","newPassword":"ChangedPass123"}
                        """.formatted(current));
    }

    private MockHttpServletRequestBuilder requestReset(String email) {
        return post("/api/v1/auth/request-password-reset").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\"}".formatted(email));
    }

    private MockHttpServletRequestBuilder resetPassword(String email, String code) {
        return post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"code\":\"%s\",\"password\":\"NewPassword123\"}".formatted(email, code));
    }

    private MockHttpServletRequestBuilder login(String email, String password) {
        return post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
    }

    private String resetCodeFromMail(String email) {
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, timeout(5000)).send(message.capture());
        assertThat(message.getValue().getTo()).containsExactly(email);
        String code = message.getValue().getText().split("\n\n")[1];
        assertThat(code).matches("[0-9]{6}");
        return code;
    }

    private String registration(String username, String email) {
        return """
                {"username":"%s","fullName":"Test User","role":"STUDENT","email":"%s","password":"%s","birthDate":"1990-01-01","personalDataConsent":true}
                """.formatted(username, email, PASSWORD);
    }
}
