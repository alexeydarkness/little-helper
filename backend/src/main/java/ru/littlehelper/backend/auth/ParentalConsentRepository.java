package ru.littlehelper.backend.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;

interface ParentalConsentRepository extends JpaRepository<ParentalConsent, Long> {
    Optional<ParentalConsent> findByUserId(Long userId);

    Optional<ParentalConsent> findByTicketHash(String ticketHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ParentalConsent c where c.ticketHash = :ticketHash")
    Optional<ParentalConsent> lockByTicketHash(String ticketHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ParentalConsent> findByApprovalHash(String approvalHash);

    boolean existsByParentEmailAndExpiresAtAfter(String parentEmail, Instant expiresAt);

    @Modifying
    @Query("delete from ParentalConsent c where c.userId is null and c.expiresAt <= :now")
    void deleteExpiredRequests(Instant now);
}
