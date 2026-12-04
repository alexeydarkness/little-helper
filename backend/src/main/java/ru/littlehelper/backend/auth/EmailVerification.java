package ru.littlehelper.backend.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ru.littlehelper.backend.common.ApiException;
import ru.littlehelper.backend.user.User;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class EmailVerification {
    private static final String PURPOSE = "email-verification";
    private final EmailCodeDelivery codes;
    private final boolean enabled;

    EmailVerification(EmailCodeDelivery codes,
                      @Value("${app.email-verification.enabled}") boolean enabled) {
        this.codes = codes;
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public String issue(User user) {
        String code;
        do {
            code = codes.newCode();
        } while (matches(user, code));
        Instant now = Instant.now();
        user.requireEmailVerification(codes.hash(PURPOSE, user.getEmail(), code), now, now.plus(EmailCodeDelivery.LIFETIME));
        return code;
    }

    public void resend(User user) {
        Instant sentAt = user.getVerificationSentAt();
        if (sentAt != null && Instant.now().isBefore(sentAt.plus(EmailCodeDelivery.RESEND_DELAY))) {
            throw ApiException.conflict("Запросить новое письмо можно через минуту");
        }
        send(user, issue(user));
    }

    public void send(User user, String code) {
        codes.send(user.getEmail(), "Код подтверждения Little Helper", "Введите этот код в Little Helper:\n\n"
                + code + "\n\nКод действует 10 минут. Не передавайте его другим людям.");
    }

    boolean matches(User user, String code) {
        return codes.matches(user.getVerificationTokenHash(), PURPOSE, user.getEmail(), code);
    }

    static String legacyHash(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
