package ru.littlehelper.backend.auth;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import ru.littlehelper.backend.common.ApiException;
import ru.littlehelper.backend.user.User;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class EmailVerification {
    private static final Duration LIFETIME = Duration.ofHours(1);
    private static final Duration RESEND_DELAY = Duration.ofMinutes(1);
    private final SecureRandom random = new SecureRandom();
    private final ObjectProvider<JavaMailSender> mail;
    private final String sender;
    private final String host;
    private final boolean enabled;

    EmailVerification(ObjectProvider<JavaMailSender> mail,
                      @Value("${app.email-verification.from}") String sender,
                      @Value("${spring.mail.host}") String host,
                      @Value("${app.email-verification.enabled}") boolean enabled) {
        this.mail = mail;
        this.sender = sender;
        this.host = host;
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public String issue(User user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        user.requireEmailVerification(hash(code), Instant.now().plus(LIFETIME));
        return code;
    }

    public void resend(User user) {
        Instant expiry = user.getVerificationExpiresAt();
        if (expiry != null && Instant.now().isBefore(expiry.minus(LIFETIME).plus(RESEND_DELAY))) {
            throw ApiException.conflict("Запросить новое письмо можно через минуту");
        }
        send(user, issue(user));
    }

    public void send(User user, String code) {
        JavaMailSender client = mail.getIfAvailable();
        if (client == null || sender.isBlank() || host.isBlank()) throw mailUnavailable();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(user.getEmail());
        message.setSubject("Little Helper — подтверждение почты");
        message.setText("Вставьте этот код на экране подтверждения почты в Little Helper:\n\n"
                + code + "\n\nКод действует 1 час. Не передавайте его другим людям.");
        try {
            client.send(message);
        } catch (MailException failure) {
            throw mailUnavailable();
        }
    }

    static String hash(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static ApiException mailUnavailable() {
        return ApiException.unavailable("Не удалось отправить письмо. Повторите попытку позже.");
    }
}
