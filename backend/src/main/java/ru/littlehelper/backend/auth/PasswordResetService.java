package ru.littlehelper.backend.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import ru.littlehelper.backend.common.ApiException;
import ru.littlehelper.backend.user.ContactFormat;
import ru.littlehelper.backend.user.User;
import ru.littlehelper.backend.user.UserRepository;

import java.time.Instant;

@Service
public class PasswordResetService {
    private static final Logger LOG = LoggerFactory.getLogger(PasswordResetService.class);
    private static final String PURPOSE = "password-reset";

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final EmailCodeDelivery codes;
    private final ApplicationEventPublisher events;
    private final TaskExecutor executor;
    private final ParentalConsentService consent;

    PasswordResetService(UserRepository users, PasswordEncoder passwords, EmailCodeDelivery codes,
                         ParentalConsentService consent, ApplicationEventPublisher events, @Qualifier("applicationTaskExecutor") TaskExecutor executor) {
        this.users = users;
        this.consent = consent;
        this.passwords = passwords;
        this.codes = codes;
        this.events = events;
        this.executor = executor;
    }

    @Transactional
    public void request(String address) {
        String email = ContactFormat.validatedEmail(address);
        codes.requireConfigured();
        User user = users.findByEmailForUpdate(email).filter(User::isEmailVerified).orElse(null);
        if (user == null) return;

        Instant now = Instant.now();
        Instant expiresAt = user.getPasswordResetExpiresAt();
        if (expiresAt != null && now.isBefore(expiresAt.minus(EmailCodeDelivery.LIFETIME).plus(EmailCodeDelivery.RESEND_DELAY))) {
            return;
        }

        String code;
        do {
            code = codes.newCode();
        } while (codes.matches(user.getPasswordResetHash(), PURPOSE, email, code));
        user.issuePasswordReset(codes.hash(PURPOSE, email, code), now.plus(EmailCodeDelivery.LIFETIME));
        events.publishEvent(new PasswordMail(consent.passwordMailRecipient(user), "Код восстановления пароля Little Helper",
                "Введите этот код в Little Helper для аккаунта " + email + ":\n\n" + code
                + "\n\nКод действует 10 минут. Если вы не запрашивали восстановление, проигнорируйте письмо."));
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void reset(String address, String code, String password) {
        if (AuthService.tooLongForBcrypt(password)) throw ApiException.badRequest("Слишком длинный пароль");
        String email = ContactFormat.validatedEmail(address);
        ApiException invalid = ApiException.badRequest("Код недействителен или просрочен");
        User user = users.findByEmailForUpdate(email).filter(User::isEmailVerified).orElseThrow(() -> invalid);
        Instant expiresAt = user.getPasswordResetExpiresAt();
        if (expiresAt == null || !expiresAt.isAfter(Instant.now())
                || user.getPasswordResetAttempts() >= EmailCodeDelivery.MAX_ATTEMPTS) throw invalid;
        if (!codes.matches(user.getPasswordResetHash(), PURPOSE, email, code)) {
            user.recordPasswordResetFailure();
            throw invalid;
        }
        user.resetPassword(passwords.encode(password));
    }

    @Transactional
    public void change(Long id, String currentPassword, String newPassword) {
        User user = users.findByIdForUpdate(id).orElseThrow(() -> ApiException.unauthorized("Войдите снова"));
        if (AuthService.tooLongForBcrypt(currentPassword) || !passwords.matches(currentPassword, user.getPasswordHash())) {
            throw ApiException.badRequest("Неверный текущий пароль");
        }
        if (AuthService.tooLongForBcrypt(newPassword)) throw ApiException.badRequest("Слишком длинный пароль");
        user.resetPassword(passwords.encode(newPassword));
        events.publishEvent(new PasswordMail(consent.passwordMailRecipient(user), "Пароль Little Helper изменён",
                "Пароль аккаунта " + user.getEmail() + " изменён. Если это сделали не вы, восстановите пароль в приложении."));
    }

    // Send after commit and off the request thread so SMTP does not reveal registered addresses by response time.
    @TransactionalEventListener
    public void deliver(PasswordMail mail) {
        try {
            executor.execute(() -> {
                try {
                    codes.send(mail.email(), mail.subject(), mail.body());
                } catch (ApiException failure) {
                    LOG.warn("Password email could not be sent");
                }
            });
        } catch (TaskRejectedException failure) {
            LOG.warn("Password email could not be queued");
        }
    }

    private record PasswordMail(String email, String subject, String body) {}
}
