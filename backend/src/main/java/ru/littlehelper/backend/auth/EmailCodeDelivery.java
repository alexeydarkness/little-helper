package ru.littlehelper.backend.auth;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import ru.littlehelper.backend.common.ApiException;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;

@Service
class EmailCodeDelivery {
    static final int MAX_ATTEMPTS = 5;
    static final Duration LIFETIME = Duration.ofMinutes(10);
    static final Duration RESEND_DELAY = Duration.ofMinutes(1);

    private final SecureRandom random = new SecureRandom();
    private final ObjectProvider<JavaMailSender> mail;
    private final SecretKey key;
    private final String sender;
    private final String host;

    EmailCodeDelivery(ObjectProvider<JavaMailSender> mail, @Qualifier("jwtSecretKey") SecretKey key,
                      @Value("${app.email-verification.from}") String sender, @Value("${spring.mail.host}") String host) {
        this.mail = mail;
        this.key = key;
        this.sender = sender;
        this.host = host;
    }

    String newCode() {
        return String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
    }

    String hash(String purpose, String email, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            String input = "little-helper:" + purpose + "\n" + email + "\n" + code;
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Could not hash email code", error);
        }
    }

    boolean matches(String expected, String purpose, String email, String code) {
        return expected != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                hash(purpose, email, code).getBytes(StandardCharsets.US_ASCII));
    }

    void requireConfigured() {
        mailClient();
    }

    private JavaMailSender mailClient() {
        JavaMailSender client = mail.getIfAvailable();
        if (client == null || sender.isBlank() || host.isBlank()) throw mailUnavailable();
        return client;
    }

    void send(String email, String subject, String text) {
        JavaMailSender client = mailClient();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(email);
        message.setSubject(subject);
        message.setText(text);
        try {
            client.send(message);
        } catch (MailException failure) {
            throw mailUnavailable();
        }
    }

    private static ApiException mailUnavailable() {
        return ApiException.unavailable("Не удалось отправить письмо. Повторите попытку позже.");
    }
}
