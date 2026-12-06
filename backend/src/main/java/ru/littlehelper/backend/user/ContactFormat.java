package ru.littlehelper.backend.user;

import java.util.Locale;
import java.util.regex.Pattern;
import ru.littlehelper.backend.common.ApiException;

public final class ContactFormat {
    private static final String EMAIL_ATOM = "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final Pattern EMAIL_LOCAL = Pattern.compile(EMAIL_ATOM + "(?:\\." + EMAIL_ATOM + ")*");
    private static final Pattern EMAIL_DOMAIN = Pattern.compile(
            "(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+"
                    + "(?:[A-Za-z]{2,63}|[Xx][Nn]--[A-Za-z0-9](?:[A-Za-z0-9-]{0,57}[A-Za-z0-9])?)");
    private static final Pattern PHONE = Pattern.compile("\\+?(?:[0-9]|\\([0-9]+\\))(?:[ -]*(?:[0-9]|\\([0-9]+\\)))*");
    private static final Pattern PHONE_SEPARATORS = Pattern.compile("[ ()-]");

    private ContactFormat() {
    }

    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static String validatedEmail(String input) {
        String email = input.trim();
        if (email.length() > 100) throw ApiException.badRequest("Email: максимум 100 символов");
        int separator = email.indexOf('@');
        if (separator < 1 || separator > 64
                || !EMAIL_LOCAL.matcher(email.substring(0, separator)).matches()
                || !EMAIL_DOMAIN.matcher(email.substring(separator + 1)).matches()) {
            throw ApiException.badRequest("Введите email в формате name@example.ru");
        }
        return normalizeEmail(email);
    }

    public static String validatedPhone(String input) {
        if (input == null || input.isBlank()) return null;
        String phone = input.trim();
        if (phone.length() > 30 || !PHONE.matcher(phone).matches()) throw invalidPhone();
        String normalized = PHONE_SEPARATORS.matcher(phone).replaceAll("");
        boolean international = normalized.startsWith("+");
        int digits = normalized.length() - (international ? 1 : 0);
        if (digits < 10 || digits > 15 || (international && normalized.charAt(1) == '0')) {
            throw invalidPhone();
        }
        return normalized;
    }

    private static ApiException invalidPhone() {
        return ApiException.badRequest("Введите номер телефона: 10–15 цифр, например +7 900 123-45-67");
    }
}
