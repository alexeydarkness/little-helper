package ru.littlehelper.backend.user;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.littlehelper.backend.common.ApiException;

import java.nio.charset.StandardCharsets;

@Service
class AccountDeletion {
    private final UserRepository users;
    private final JdbcTemplate database;
    private final PasswordEncoder passwords;

    AccountDeletion(UserRepository users, JdbcTemplate database, PasswordEncoder passwords) {
        this.users = users;
        this.database = database;
        this.passwords = passwords;
    }

    @Transactional
    public void delete(Long userId, String password) {
        User user = users.findByIdForUpdate(userId)
                .orElseThrow(() -> ApiException.unauthorized("Пользователь не найден"));
        if (password.getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(password, user.getPasswordHash())) {
            throw ApiException.badRequest("Неверный пароль");
        }
        database.update("DELETE FROM learning_connections WHERE tutor_id = ? OR student_id = ?", userId, userId);
        database.update("DELETE FROM lessons WHERE tutor_id = ? OR student_id = ?", userId, userId);
        users.delete(user);
    }
}
