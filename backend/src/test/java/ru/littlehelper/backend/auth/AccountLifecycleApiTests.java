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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.email-verification.enabled=true", "app.email-verification.from=sender@example.com",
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
    @MockitoBean JavaMailSender mail;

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
                {"username":"%s","fullName":"Test User","role":"STUDENT","email":"%s","password":"%s"}
                """.formatted(username, email, PASSWORD);
    }
}
