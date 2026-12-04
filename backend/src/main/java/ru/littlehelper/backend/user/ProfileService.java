package ru.littlehelper.backend.user;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.littlehelper.backend.common.ApiException;
import ru.littlehelper.backend.auth.AuthService;
import ru.littlehelper.backend.auth.EmailVerification;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Objects;

@Service
public class ProfileService {
    private final UserRepository users;

    private final EmailVerification verification;
    private final PasswordEncoder passwords;

    public ProfileService(UserRepository users, EmailVerification verification, PasswordEncoder passwords) {
        this.users = users;
        this.verification = verification;
        this.passwords = passwords;
    }

    @Transactional
    public UserResponse update(Long userId, UpdateProfileRequest request) {
        User user = users.findByIdForUpdate(userId)
                .orElseThrow(() -> ApiException.unauthorized("Пользователь не найден"));
        String username = request.username().trim();
        String email = ContactFormat.normalizeEmail(request.email());
        boolean emailChanged = !email.equals(user.getEmail());
        if (emailChanged) {
            email = ContactFormat.validatedEmail(request.email());
            String password = request.currentPassword();
            if (password == null || password.isBlank()) {
                throw ApiException.badRequest("Введите текущий пароль для смены почты");
            }
            if (AuthService.tooLongForBcrypt(password) || !passwords.matches(password, user.getPasswordHash())) {
                throw ApiException.badRequest("Текущий пароль введён неверно");
            }
        }
        String phone = Objects.equals(request.phone(), user.getPhone())
                ? user.getPhone() : ContactFormat.validatedPhone(request.phone());
        if (users.existsByUsernameIgnoreCaseAndIdNot(username, userId)) {
            throw ApiException.conflict("Этот никнейм уже занят");
        }
        if (users.existsByEmailAndIdNot(email, userId)) {
            throw ApiException.conflict("Этот email уже используется");
        }
        validateAvatar(request.avatarBase64());
        if (request.questionnaire() != null) request.questionnaire().applyTo(user);
        if (user.getRole() == Role.STUDENT && request.lookingForTutor() != null) {
            user.updateTutorSearchPreference(request.lookingForTutor());
        }
        user.updateProfile(username, email, request.fullName().trim(), phone, request.avatarBase64());
        String code = emailChanged && verification.enabled() ? verification.issue(user) : null;
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException error) {
            throw ApiException.conflict("Никнейм или email уже используется");
        }
        if (code != null) verification.send(user, code);
        return UserResponse.from(user);
    }

    private void validateAvatar(String avatar) {
        if (avatar == null || avatar.isEmpty()) return;
        try {
            byte[] bytes = Base64.getDecoder().decode(avatar);
            if (bytes.length > 300000) throw ApiException.badRequest("Слишком большое фото");
            try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw ApiException.badRequest("Выберите фото JPEG или PNG");
                var reader = readers.next();
                try {
                    reader.setInput(input);
                    String format = reader.getFormatName();
                    if (!(format.equalsIgnoreCase("JPEG") || format.equalsIgnoreCase("PNG"))
                            || reader.getWidth(0) > 1024 || reader.getHeight(0) > 1024) {
                        throw ApiException.badRequest("Фото должно быть JPEG или PNG размером до 1024×1024");
                    }
                    reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException error) {
            throw ApiException.badRequest("Не удалось прочитать фото");
        }
    }
}
