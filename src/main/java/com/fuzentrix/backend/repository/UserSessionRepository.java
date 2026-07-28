package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

    Optional<UserSession> findByRefreshTokenHash(String refreshTokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM UserSession s
            JOIN FETCH s.user
            WHERE s.refreshTokenHash = :refreshTokenHash
            """)
    Optional<UserSession> findByRefreshTokenHashForUpdate(
            @Param("refreshTokenHash") String refreshTokenHash);

    /**
     * Deletes expired or revoked sessions for a specific user.
     * Called on each login to prevent session rows from accumulating indefinitely.
     */
    @Modifying
    @Query("""
            DELETE FROM UserSession s
            WHERE s.user.id = :userId
            AND (s.expiresAt < :now OR s.isRevoked = true)
            """)
    void deleteExpiredOrRevokedSessionsForUser(@Param("userId") UUID userId, @Param("now") OffsetDateTime now);

    /**
     * Deletes all expired or revoked sessions across all users.
     * Used by the scheduled cleanup job (when enabled).
     */
    @Modifying
    @Query("""
            DELETE FROM UserSession s
            WHERE s.expiresAt < :now OR s.isRevoked = true
            """)
    void deleteAllExpiredOrRevokedSessions(@Param("now") OffsetDateTime now);

    @Modifying
    @Query("""
            UPDATE UserSession s
            SET s.isRevoked = true
            WHERE s.user.id = :userId
            AND s.isRevoked = false
            """)
    void revokeAllSessionsForUser(@Param("userId") UUID userId);

    @Query("""
            SELECT s FROM UserSession s
            WHERE s.user.id = :userId
              AND s.isRevoked = FALSE
              AND s.expiresAt > :now
            """)
    List<UserSession> findActiveSessionsByUserId(
            @Param("userId") UUID userId,
            @Param("now") OffsetDateTime now);

    @Query("""
            SELECT s FROM UserSession s
            WHERE s.id = :sessionId
              AND s.user.id = :userId
              AND s.isRevoked = FALSE
              AND s.expiresAt > :now
            """)
    Optional<UserSession> findActiveSessionByIdAndUserId(
            @Param("sessionId") UUID sessionId,
            @Param("userId") UUID userId,
            @Param("now") OffsetDateTime now);

    @Modifying
    @Query(value = """
            UPDATE user_sessions
            SET last_activity_at = GREATEST(last_activity_at, :activityAt)
            WHERE id = :sessionId
              AND user_id = :userId
              AND is_revoked = FALSE
              AND expires_at > :activityAt
            """, nativeQuery = true)
    int touchActiveSession(
            @Param("sessionId") UUID sessionId,
            @Param("userId") UUID userId,
            @Param("activityAt") OffsetDateTime activityAt);

    @Modifying
    @Query("""
            UPDATE UserSession s SET s.isRevoked = TRUE
            WHERE s.user.id = :userId
              AND s.isRevoked = FALSE
              AND s.expiresAt > :now
            """)
    int revokeAllActiveSessionsForUser(
            @Param("userId") UUID userId,
            @Param("now") OffsetDateTime now);

    long countByUserIdAndIsRevokedFalseAndExpiresAtAfter(UUID userId, OffsetDateTime now);

    // Admin view — all sessions including revoked, newest first
    List<UserSession> findByUser_IdOrderByCreatedAtDesc(UUID userId);
}
