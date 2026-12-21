package ru.littlehelper.backend.user;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Locale;

@Entity
@Table(name = "users")
public class User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true, length = 30)
	private String username;

	@Column(name = "username_key", nullable = false, unique = true, length = 30)
	private String usernameKey;

	@Column(nullable = false, unique = true, length = 100)
	private String email;

	@Column(name = "password_hash", nullable = false, length = 100)
	private String passwordHash;

	@Column(name = "full_name", nullable = false, length = 100)
	private String fullName;

	@Column(length = 30)
	private String phone;

	@Column(name = "registration_age")
	private Integer registrationAge;
	@Column(name = "birth_date")
	private LocalDate birthDate;
	@Column(name = "personal_consent_at")
	private Instant personalConsentAt;
	@Column(name = "personal_consent_version")
	private String personalConsentVersion;

	public void recordRegistration(LocalDate birthDate, boolean personalConsent) {
		this.birthDate = birthDate;
		if (personalConsent) {
			personalConsentAt = Instant.now();
			personalConsentVersion = "personal-data-consent-v1";
		}
	}

	public LocalDate getBirthDate() { return birthDate; }

	@Column(name = "avatar_base64", columnDefinition = "text")
	private String avatarBase64;

	@Column(name = "tutor_subjects", length = 200)
	private String tutorSubjects;
	@Column(name = "tutor_experience_years")
	private Integer tutorExperienceYears;
	@Column(name = "tutor_lesson_price")
	private Integer tutorLessonPrice;

	@Column(name = "email_verified", nullable = false)
	private boolean emailVerified = true;

	@Column(name = "verification_token_hash", length = 64, unique = true)
	private String verificationTokenHash;

	@Column(name = "verification_expires_at")
	private Instant verificationExpiresAt;

	@Column(name = "verification_sent_at")
	private Instant verificationSentAt;

	@Column(name = "verification_attempts", nullable = false)
	private int verificationAttempts;

	@Column(name = "password_reset_hash", length = 64)
	private String passwordResetHash;

	@Column(name = "password_reset_expires_at")
	private Instant passwordResetExpiresAt;

	@Column(name = "password_reset_attempts", nullable = false)
	private int passwordResetAttempts;

	@Column(name = "session_version", nullable = false)
	private int sessionVersion;

	@Column(name = "looking_for_tutor", nullable = false)
	private boolean lookingForTutor;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private Role role;

	@Column(nullable = false)
	private int balance = 0;

	@Column(name = "active_frame_id", nullable = false, length = 40)
	private String activeFrameId = "frame_default";

	@Column(name = "active_background_id", nullable = false, length = 40)
	private String activeBackgroundId = "bg_default";

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt = Instant.now();

	protected User() {
	}

	public User(String username, String email, String passwordHash, String fullName, String phone, Role role) {
		this(username, email, passwordHash, fullName, phone, role, null);
	}

	public User(String username, String email, String passwordHash, String fullName, String phone, Role role,
				Integer registrationAge) {
		this.username = username;
		this.usernameKey = username.toLowerCase(Locale.ROOT);
		this.email = email;
		this.passwordHash = passwordHash;
		this.fullName = fullName;
		this.phone = phone;
		this.role = role;
		this.registrationAge = registrationAge;
	}

	public Long getId() {
		return id;
	}

	public String getUsername() {
		return username;
	}

	public String getEmail() {
		return email;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public String getPasswordResetHash() {
		return passwordResetHash;
	}

	public Instant getPasswordResetExpiresAt() {
		return passwordResetExpiresAt;
	}

	public int getPasswordResetAttempts() {
		return passwordResetAttempts;
	}

	public int getSessionVersion() {
		return sessionVersion;
	}

	public void issuePasswordReset(String hash, Instant expiresAt) {
		passwordResetHash = hash;
		passwordResetExpiresAt = expiresAt;
		passwordResetAttempts = 0;
	}

	public void recordPasswordResetFailure() {
		passwordResetAttempts++;
	}

	public void resetPassword(String hash) {
		passwordHash = hash;
		sessionVersion++;
		clearPasswordReset();
	}

	private void clearPasswordReset() {
		passwordResetHash = null;
		passwordResetExpiresAt = null;
		passwordResetAttempts = 0;
	}

	public String getFullName() {
		return fullName;
	}

	public String getPhone() {
		return phone;
	}

	public Role getRole() {
		return role;
	}

	public boolean isEmailVerified() {
		return emailVerified;
	}

	public Instant getVerificationExpiresAt() {
		return verificationExpiresAt;
	}

	public String getVerificationTokenHash() {
		return verificationTokenHash;
	}

	public Instant getVerificationSentAt() {
		return verificationSentAt;
	}

	public int getVerificationAttempts() {
		return verificationAttempts;
	}

	public void recordVerificationFailure() {
		verificationAttempts++;
	}

	public void requireEmailVerification(String tokenHash, Instant sentAt, Instant expiresAt) {
		emailVerified = false;
		verificationTokenHash = tokenHash;
		verificationSentAt = sentAt;
		verificationExpiresAt = expiresAt;
		verificationAttempts = 0;
	}

	public void verifyEmail() {
		emailVerified = true;
		verificationTokenHash = null;
		verificationSentAt = null;
		verificationExpiresAt = null;
		verificationAttempts = 0;
	}

	public boolean isLookingForTutor() {
		return lookingForTutor;
	}

	void updateTutorSearchPreference(boolean lookingForTutor) {
		this.lookingForTutor = lookingForTutor;
	}

	public String getAvatarBase64() {
		return avatarBase64;
	}

	TutorQuestionnaire tutorQuestionnaire() {
		return tutorSubjects == null ? null : new TutorQuestionnaire(tutorSubjects, tutorExperienceYears, tutorLessonPrice);
	}

	void updateTutorQuestionnaire(String subjects, Integer experienceYears, Integer lessonPrice) {
		this.tutorSubjects = subjects;
		this.tutorExperienceYears = experienceYears;
		this.tutorLessonPrice = lessonPrice;
	}

	public void updateProfile(String username, String email, String fullName, String phone, String avatar) {
		if (!this.email.equals(email)) clearPasswordReset();
		this.username = username;
		this.usernameKey = username.toLowerCase(Locale.ROOT);
		this.email = email;
		this.fullName = fullName;
		this.phone = phone == null ? null : phone.trim();
		if (avatar != null) this.avatarBase64 = avatar.isEmpty() ? null : avatar;
	}

	public int getBalance() {
		return balance;
	}

	public String getActiveFrameId() {
		return activeFrameId;
	}

	public String getActiveBackgroundId() {
		return activeBackgroundId;
	}

	public void selectFrame(String itemId) {
		activeFrameId = itemId;
	}

	public void selectBackground(String itemId) {
		activeBackgroundId = itemId;
	}

	public void creditGradeCoins(int coins) {
		if (role != Role.STUDENT || coins <= 0) throw new IllegalArgumentException("Некорректная награда ученика");
		balance = Math.addExact(balance, coins);
	}

	public boolean trySpendCoins(int price) {
		if (price < 0) throw new IllegalArgumentException("Цена не может быть отрицательной");
		if (balance < price) return false;
		balance -= price;
		return true;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
