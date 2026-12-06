package ru.littlehelper.backend.auth;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "parental_consents")
class ParentalConsent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "registration_age", nullable = false)
    private int age;
    @Column(name = "birth_date")
    private LocalDate birthDate;
    @Column(name = "child_email_hash", nullable = false, length = 64)
    private String childEmailHash;
    @Column(name = "parent_email", nullable = false, length = 100)
    private String parentEmail;
    @Column(name = "ticket_hash", nullable = false, unique = true, length = 64)
    private String ticketHash;
    @Column(name = "approval_hash", unique = true, length = 64)
    private String approvalHash;
    @Column(name = "notice_version", nullable = false, length = 40)
    private String noticeVersion;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "approved_at")
    private Instant approvedAt;
    @Column(name = "user_id", unique = true)
    private Long userId;

    protected ParentalConsent() {}

    ParentalConsent(int age, LocalDate birthDate, String childEmailHash, String parentEmail, String ticketHash, String approvalHash,
                    String noticeVersion, Instant expiresAt) {
        this.age = age;
        this.birthDate = birthDate;
        this.childEmailHash = childEmailHash;
        this.parentEmail = parentEmail;
        this.ticketHash = ticketHash;
        this.approvalHash = approvalHash;
        this.noticeVersion = noticeVersion;
        this.expiresAt = expiresAt;
    }

    boolean availableAt(Instant now) {
        return userId == null && expiresAt.isAfter(now);
    }

    boolean approved() {
        return approvedAt != null;
    }

    boolean matchesChild(String emailHash) {
        return childEmailHash.equals(emailHash);
    }

    String parentEmail() { return parentEmail; }

    boolean matchesRegistration(LocalDate birthDate, String emailHash) {
        return birthDate.equals(this.birthDate) && matchesChild(emailHash);
    }

    void approve(Instant now) {
        approvedAt = now;
        approvalHash = null;
    }

    void attachTo(Long userId) {
        this.userId = userId;
    }
}
