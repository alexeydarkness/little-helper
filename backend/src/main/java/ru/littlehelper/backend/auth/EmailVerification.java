package ru.littlehelper.backend.auth;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import ru.littlehelper.backend.common.ApiException;
import ru.littlehelper.backend.user.User;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class EmailVerification {
    static final int MAX_ATTEMPTS = 5;
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final Duration RESEND_DELAY = Duration.ofMinutes(1);
    private final SecureRandom random = new SecureRandom();
    private final ObjectProvider<JavaMailSender> mail;
    private final SecretKey verificationKey;
    private final String sender;
    private final String host;
    private final boolean enabled;

    EmailVerification(ObjectProvider<JavaMailSender> mail,
                      @Qualifier("jwtSecretKey") SecretKey verificationKey,
                      @Value("${app.email-verification.from}") String sender,
                      @Value("${spring.mail.host}") String host,
                      @Value("${app.email-verification.enabled}") boolean enabled) {
        this.mail = mail;
        this.verificationKey = verificationKey;
        this.sender = sender;
        this.host = host;
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public String issue(User user) {
        String code;
        do {
            code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        } while (matches(user, code));
        Instant now = Instant.now();
        user.requireEmailVerification(hash(user.getEmail(), code), now, now.plus(LIFETIME));
        return code;
    }

    public void resend(User user) {
        Instant sentAt = user.getVerificationSentAt();
        if (sentAt != null && Instant.now().isBefore(sentAt.plus(RESEND_DELAY))) {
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
        message.setSubject("Код подтверждения Little Helper");
        message.setText("Введите этот код в Little Helper:\n\n"
                + code + "\n\nКод действует 10 минут. Не передавайте его другим людям.");
        try {
            client.send(message);
        } catch (MailException failure) {
            throw mailUnavailable();
        }
    }

    boolean matches(User user, String code) {
        String expected = user.getVerificationTokenHash();
        return expected != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                hash(user.getEmail(), code).getBytes(StandardCharsets.US_ASCII));
    }

    private String hash(String email, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(verificationKey);
            return HexFormat.of().formatHex(mac.doFinal(("little-helper:email-verification\n" + email + "\n" + code)
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Could not hash email verification code", error);
        }
    }

    static String legacyHash(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static ApiException mailUnavailable() {
        return ApiException.unavailable("Не удалось отправить письмо. Повторите попытку позже.");
    }
}
