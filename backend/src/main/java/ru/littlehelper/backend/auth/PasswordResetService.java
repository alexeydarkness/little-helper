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
class PasswordResetService {
    private static final Logger LOG = LoggerFactory.getLogger(PasswordResetService.class);
    private static final String PURPOSE = "password-reset";

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final EmailCodeDelivery codes;
    private final ApplicationEventPublisher events;
    private final TaskExecutor executor;

    PasswordResetService(UserRepository users, PasswordEncoder passwords, EmailCodeDelivery codes,
                         ApplicationEventPublisher events, @Qualifier("applicationTaskExecutor") TaskExecutor executor) {
        this.users = users;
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
        events.publishEvent(new ResetMail(email, code));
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

    // Send after commit and off the request thread so SMTP does not reveal registered addresses by response time.
    @TransactionalEventListener
    public void deliver(ResetMail mail) {
        try {
            executor.execute(() -> {
                try {
                    codes.send(mail.email(), "Код восстановления пароля Little Helper",
                            "Введите этот код в Little Helper:\n\n" + mail.code()
                            + "\n\nКод действует 10 минут. Если вы не запрашивали смену пароля, проигнорируйте письмо.");
                } catch (ApiException failure) {
                    LOG.warn("Password reset email could not be sent");
                }
            });
        } catch (TaskRejectedException failure) {
            LOG.warn("Password reset email could not be queued");
        }
    }

    private record ResetMail(String email, String code) {}
}
