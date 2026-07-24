package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserSession;
import com.fuzentrix.backend.exception.SessionIdleTimeoutException;
import com.fuzentrix.backend.exception.UnauthorizedException;
import com.fuzentrix.backend.repository.UserSessionRepository;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.JwtService;
import com.fuzentrix.backend.security.TokenHashUtil;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RefreshTokenRotationService {

    private final UserSessionRepository sessionRepository;
    private final JwtService jwtService;
    private final RedisSessionService redisSessionService;

    @Value("${app.jwt.refresh-token.expiration}")
    private long refreshExpiration;

    @Value("${app.session.inactivity-timeout-ms:3600000}")
    private long inactivityTimeoutMs;

    @Transactional(noRollbackFor = SessionIdleTimeoutException.class)
    public RefreshTokenPair rotate(String submittedRefreshToken, String submittedTokenHash) {
        UserSession session = sessionRepository.findByRefreshTokenHashForUpdate(submittedTokenHash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));

        OffsetDateTime now = OffsetDateTime.now();
        if (Boolean.TRUE.equals(session.getIsRevoked())) {
            throw new UnauthorizedException("Refresh token expired or revoked");
        }

        if (session.getLastActivityAt() == null
                || !session.getLastActivityAt().isAfter(
                        now.minus(Duration.ofMillis(inactivityTimeoutMs)))) {
            session.setIsRevoked(true);
            sessionRepository.save(session);
            throw new SessionIdleTimeoutException();
        }

        if (!session.getExpiresAt().isAfter(now)) {
            throw new UnauthorizedException("Refresh token expired or revoked");
        }

        User user = session.getUser();
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new UnauthorizedException("User account is inactive");
        }

        CustomUserDetails userDetails = new CustomUserDetails(user);
        validateSubmittedToken(submittedRefreshToken, session, userDetails);

        boolean isStudent = user.getRoles().stream()
                .anyMatch(role -> "STUDENT".equals(role.getName()));
        if (isStudent && !redisSessionService.isSessionActive(
                user.getId().toString(),
                session.getId().toString()
        )) {
            throw new UnauthorizedException("SESSION_REPLACED");
        }

        Map<String, Object> claims = new HashMap<>();
        claims.put("sessionId", session.getId().toString());
        String newAccessToken = jwtService.generateToken(claims, userDetails);
        String newRefreshToken = jwtService.generateRefreshToken(claims, userDetails);

        session.setRefreshTokenHash(TokenHashUtil.hash(newRefreshToken));
        session.setLastActivityAt(now);
        session.setExpiresAt(now.plus(Duration.ofMillis(refreshExpiration)));
        sessionRepository.save(session);

        if (isStudent) {
            registerAfterCommit(() -> redisSessionService.saveActiveSession(
                    user.getId().toString(),
                    session.getId().toString(),
                    refreshExpiration
            ));
        }

        return new RefreshTokenPair(newAccessToken, newRefreshToken);
    }

    private void validateSubmittedToken(
            String submittedRefreshToken,
            UserSession session,
            CustomUserDetails userDetails
    ) {
        try {
            String tokenSessionId = jwtService.extractSessionId(submittedRefreshToken);
            if (!session.getId().toString().equals(tokenSessionId)
                    || !jwtService.isTokenValid(submittedRefreshToken, userDetails)) {
                throw new UnauthorizedException("Invalid refresh token");
            }
        } catch (JwtException | IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid refresh token", ex);
        }
    }

    private void registerAfterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
