package ru.littlehelper.backend.auth;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.littlehelper.backend.common.ApiException;
import ru.littlehelper.backend.user.ContactFormat;
import ru.littlehelper.backend.user.User;
import ru.littlehelper.backend.user.UserRepository;
import ru.littlehelper.backend.user.UserResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

@Service
public class AuthService {

	private static final int BCRYPT_MAX_BYTES = 72;

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final EmailVerification verification;
	private final ParentalConsentService parentalConsent;

	public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService,
			EmailVerification verification, ParentalConsentService parentalConsent) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.verification = verification;
		this.parentalConsent = parentalConsent;
	}

	@Transactional
	public AuthResponse register(RegisterRequest request) {
		if (tooLongForBcrypt(request.password())) {
			throw ApiException.badRequest("Слишком длинный пароль");
		}
		String email = ContactFormat.validatedEmail(request.email());
		String phone = ContactFormat.validatedPhone(request.phone());
		String username = request.username().trim();
		ParentalConsent consent = parentalConsent.approvalForRegistration(request.birthDate(), email, request.consentTicket());

		if (consent == null && !Boolean.TRUE.equals(request.personalDataConsent())) {
			throw ApiException.badRequest("Подтвердите согласие на обработку персональных данных");
		}
		if (users.existsByEmail(email)) {
			throw ApiException.conflict("Пользователь с таким email уже существует");
		}
		if (users.existsByUsernameIgnoreCase(username)) {
			throw ApiException.conflict("Этот никнейм уже занят");
		}

		User user = new User(
				username,
				email,
				passwordEncoder.encode(request.password()),
				request.fullName().trim(),
				phone,
				request.role(),
				ParentalConsentService.registrationAge(request.birthDate())
		);
		user.recordRegistration(request.birthDate(), consent == null);
		String code = verification.enabled() ? verification.issue(user) : null;
		try {
			users.saveAndFlush(user);
		} catch (DataIntegrityViolationException e) {
			throw ApiException.conflict("Пользователь с такими данными уже существует");
		}
		if (consent != null) consent.attachTo(user.getId());
		if (code != null) {
			verification.send(user, code);
			return new AuthResponse(null, UserResponse.from(user));
		}
		return toResponse(user);
	}

	public AuthResponse login(LoginRequest request) {
		User user = authenticate(request, false);
		if (!user.isEmailVerified()) throw ApiException.forbidden("Подтвердите почту, чтобы войти");
		return toResponse(user);
	}

	// An incorrect code must consume its attempt even when the response is an error.
	@Transactional(noRollbackFor = ApiException.class)
	public AuthResponse confirmEmail(String email, String code) {
		ApiException invalid = ApiException.badRequest("Код недействителен или просрочен");
		boolean shortCode = code.length() == 6;
		String normalizedEmail = email == null ? "" : ContactFormat.normalizeEmail(email);
		if (shortCode && normalizedEmail.isEmpty()) throw ApiException.badRequest("Укажите почту для подтверждения");
		User user = (shortCode ? users.findByEmailForUpdate(normalizedEmail)
				: users.findByVerificationTokenForUpdate(EmailVerification.legacyHash(code))).orElseThrow(() -> invalid);
		if (!normalizedEmail.isEmpty() && !normalizedEmail.equals(user.getEmail())) throw invalid;

		Instant expiresAt = user.getVerificationExpiresAt();
		if (user.isEmailVerified() || expiresAt == null || !expiresAt.isAfter(Instant.now())) throw invalid;
		if (shortCode) {
			if (user.getVerificationSentAt() == null) throw invalid;
			if (user.getVerificationAttempts() >= EmailCodeDelivery.MAX_ATTEMPTS) throw attemptsExhausted();
			if (!verification.matches(user, code)) {
				user.recordVerificationFailure();
				if (user.getVerificationAttempts() >= EmailCodeDelivery.MAX_ATTEMPTS) throw attemptsExhausted();
				throw invalid;
			}
		}

		user.verifyEmail();
		return toResponse(user);
	}

	private static ApiException attemptsExhausted() {
		return ApiException.tooManyRequests("Попытки закончились. Запросите новый код на экране входа.");
	}

	@Transactional
	public void resendVerification(LoginRequest request) {
		User user = authenticate(request, true);
		if (user.isEmailVerified()) throw ApiException.conflict("Эта почта уже подтверждена");
		verification.resend(user);
	}

	private User authenticate(LoginRequest request, boolean lock) {
		ApiException invalid = ApiException.unauthorized("Неверный email или пароль");

		if (tooLongForBcrypt(request.password())) {
			throw invalid;
		}
		String email = ContactFormat.normalizeEmail(request.email());
		User user = (lock ? users.findByEmailForUpdate(email) : users.findByEmail(email)).orElseThrow(() -> invalid);
		if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
			throw invalid;
		}
		return user;
	}

	private AuthResponse toResponse(User user) {
		return new AuthResponse(jwtService.createToken(user), UserResponse.from(user));
	}

	public static boolean tooLongForBcrypt(String password) {
		return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
	}
}
