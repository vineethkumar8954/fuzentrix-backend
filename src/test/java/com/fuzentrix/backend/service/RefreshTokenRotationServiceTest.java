package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserSession;
import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.exception.SessionIdleTimeoutException;
import com.fuzentrix.backend.exception.UnauthorizedException;
import com.fuzentrix.backend.repository.UserSessionRepository;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.JwtService;
import com.fuzentrix.backend.security.TokenHashUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenRotationServiceTest {

    @Mock
    private UserSessionRepository sessionRepository;

    @Mock
    private JwtService jwtService;

    @Mock
    private RedisSessionService redisSessionService;

    private RefreshTokenRotationService service;

    @BeforeEach
    void setUp() {
        service = new RefreshTokenRotationService(sessionRepository, jwtService, redisSessionService);
        ReflectionTestUtils.setField(service, "refreshExpiration", 604_800_000L);
        ReflectionTestUtils.setField(service, "inactivityTimeoutMs", 3_600_000L);
    }

    @Test
    void activeRefreshRotatesInPlaceAndRestartsSevenDayWindow() {
        String oldToken = "old-refresh";
        String newToken = "new-refresh";
        UserSession session = session(OffsetDateTime.now().minusMinutes(10));
        session.setCreatedAt(OffsetDateTime.now().minusDays(30));
        UUID originalSessionId = session.getId();

        when(sessionRepository.findByRefreshTokenHashForUpdate(TokenHashUtil.hash(oldToken)))
                .thenReturn(Optional.of(session));
        when(jwtService.extractSessionId(oldToken)).thenReturn(originalSessionId.toString());
        when(jwtService.isTokenValid(eq(oldToken), any(CustomUserDetails.class))).thenReturn(true);
        when(jwtService.generateToken(anyMap(), any(CustomUserDetails.class))).thenReturn("new-access");
        when(jwtService.generateRefreshToken(anyMap(), any(CustomUserDetails.class))).thenReturn(newToken);

        OffsetDateTime beforeRotation = OffsetDateTime.now();
        RefreshTokenPair pair = service.rotate(oldToken, TokenHashUtil.hash(oldToken));

        assertEquals("new-access", pair.accessToken());
        assertEquals(newToken, pair.refreshToken());
        assertEquals(originalSessionId, session.getId());
        assertEquals(TokenHashUtil.hash(newToken), session.getRefreshTokenHash());
        assertTrue(session.getLastActivityAt().isAfter(beforeRotation.minusSeconds(1)));
        assertTrue(session.getExpiresAt().isAfter(beforeRotation.plusDays(6)));
        assertFalse(session.getIsRevoked());
        verify(sessionRepository).save(session);
    }

    @Test
    void refreshAfterOneHourOfInactivityRevokesSession() {
        String oldToken = "idle-refresh";
        UserSession session = session(OffsetDateTime.now().minusHours(2));
        when(sessionRepository.findByRefreshTokenHashForUpdate(TokenHashUtil.hash(oldToken)))
                .thenReturn(Optional.of(session));

        assertThrows(
                SessionIdleTimeoutException.class,
                () -> service.rotate(oldToken, TokenHashUtil.hash(oldToken))
        );

        assertTrue(session.getIsRevoked());
        verify(sessionRepository).save(session);
        verify(jwtService, never()).generateRefreshToken(anyMap(), any());
    }

    @Test
    void revokedSessionCannotRefresh() {
        String oldToken = "revoked-refresh";
        UserSession session = session(OffsetDateTime.now().minusMinutes(5));
        session.setIsRevoked(true);
        when(sessionRepository.findByRefreshTokenHashForUpdate(TokenHashUtil.hash(oldToken)))
                .thenReturn(Optional.of(session));

        assertThrows(
                UnauthorizedException.class,
                () -> service.rotate(oldToken, TokenHashUtil.hash(oldToken))
        );

        verify(jwtService, never()).generateRefreshToken(anyMap(), any());
    }

    @Test
    void inactiveAccountCannotRefresh() {
        String oldToken = "inactive-refresh";
        UserSession session = session(OffsetDateTime.now().minusMinutes(5));
        session.getUser().setIsActive(false);
        when(sessionRepository.findByRefreshTokenHashForUpdate(TokenHashUtil.hash(oldToken)))
                .thenReturn(Optional.of(session));

        assertThrows(
                UnauthorizedException.class,
                () -> service.rotate(oldToken, TokenHashUtil.hash(oldToken))
        );

        verify(jwtService, never()).generateRefreshToken(anyMap(), any());
    }

    @Test
    void replacedStudentSessionCannotRefresh() {
        String oldToken = "replaced-refresh";
        UserSession session = session(OffsetDateTime.now().minusMinutes(5));
        Role studentRole = Role.builder().id(1L).name("STUDENT").build();
        session.getUser().setRoles(Set.of(studentRole));
        when(sessionRepository.findByRefreshTokenHashForUpdate(TokenHashUtil.hash(oldToken)))
                .thenReturn(Optional.of(session));
        when(jwtService.extractSessionId(oldToken)).thenReturn(session.getId().toString());
        when(jwtService.isTokenValid(eq(oldToken), any(CustomUserDetails.class))).thenReturn(true);
        when(redisSessionService.isSessionActive(
                session.getUser().getId().toString(),
                session.getId().toString()
        )).thenReturn(false);

        UnauthorizedException exception = assertThrows(
                UnauthorizedException.class,
                () -> service.rotate(oldToken, TokenHashUtil.hash(oldToken))
        );

        assertEquals("SESSION_REPLACED", exception.getMessage());
        verify(jwtService, never()).generateRefreshToken(anyMap(), any());
    }

    private UserSession session(OffsetDateTime lastActivityAt) {
        User user = User.builder()
                .id(UUID.randomUUID())
                .email("admin@example.com")
                .passwordHash("hash")
                .isActive(true)
                .roles(Set.of())
                .userPermissions(Set.of())
                .build();
        return UserSession.builder()
                .id(UUID.randomUUID())
                .user(user)
                .refreshTokenHash("old-hash")
                .lastActivityAt(lastActivityAt)
                .expiresAt(OffsetDateTime.now().plusDays(2))
                .isRevoked(false)
                .build();
    }
}
