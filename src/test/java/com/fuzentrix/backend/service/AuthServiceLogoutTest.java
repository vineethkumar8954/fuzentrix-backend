package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserSession;
import com.fuzentrix.backend.exception.SessionIdleTimeoutException;
import com.fuzentrix.backend.repository.RoleRepository;
import com.fuzentrix.backend.repository.UserProfileRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.repository.UserSessionRepository;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.JwtService;
import com.fuzentrix.backend.security.TokenHashUtil;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceLogoutTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserSessionRepository sessionRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private JwtService jwtService;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private UserProfileService userProfileService;

    @Mock
    private UserProfileRepository userProfileRepository;

    @Mock
    private PublicUserIdService publicUserIdService;

    @Mock
    private RedisSessionService redisSessionService;

    @Mock
    private AdminLoginTwoFactorService adminLoginTwoFactorService;

    @Mock
    private RefreshRequestCoordinator refreshRequestCoordinator;

    @Mock
    private RefreshTokenRotationService refreshTokenRotationService;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @InjectMocks
    private AuthService authService;

    @Test
    void logoutWithStaleStudentRefreshTokenDoesNotDeleteCurrentRedisSession() {
        String refreshToken = "stale-refresh-token";
        UUID userId = UUID.randomUUID();
        UUID staleSessionId = UUID.randomUUID();
        UUID activeSessionId = UUID.randomUUID();
        UserSession session = studentSession(userId, staleSessionId, refreshToken);

        when(request.getCookies()).thenReturn(new Cookie[]{new Cookie("refresh_token", refreshToken)});
        when(sessionRepository.findByRefreshTokenHash(TokenHashUtil.hash(refreshToken))).thenReturn(Optional.of(session));
        when(jwtService.extractSessionId(refreshToken)).thenReturn(staleSessionId.toString());
        when(redisSessionService.getActiveSession(userId.toString())).thenReturn(activeSessionId.toString());

        authService.logout(request, response);

        assertTrue(session.getIsRevoked());
        verify(sessionRepository).save(session);
        verify(redisSessionService, never()).deleteActiveSession(userId.toString());
    }

    @Test
    void logoutWithActiveStudentRefreshTokenDeletesRedisSession() {
        String refreshToken = "active-refresh-token";
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UserSession session = studentSession(userId, sessionId, refreshToken);

        when(request.getCookies()).thenReturn(new Cookie[]{new Cookie("refresh_token", refreshToken)});
        when(sessionRepository.findByRefreshTokenHash(TokenHashUtil.hash(refreshToken))).thenReturn(Optional.of(session));
        when(jwtService.extractSessionId(refreshToken)).thenReturn(sessionId.toString());
        when(redisSessionService.getActiveSession(userId.toString())).thenReturn(sessionId.toString());

        authService.logout(request, response);

        assertTrue(session.getIsRevoked());
        verify(sessionRepository).save(session);
        verify(redisSessionService).deleteActiveSession(userId.toString());
    }

    @Test
    void heartbeatAtomicallyUpdatesAuthenticatedSessionActivity() {
        String accessToken = "access-token";
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UserSession session = studentSession(userId, sessionId, "refresh-token");

        when(request.getCookies()).thenReturn(new Cookie[]{new Cookie("access_token", accessToken)});
        when(jwtService.extractSessionId(accessToken)).thenReturn(sessionId.toString());
        when(sessionRepository.touchActiveSession(
                eq(sessionId), eq(userId), any(OffsetDateTime.class)))
                .thenReturn(1);

        authService.recordActivity(new CustomUserDetails(session.getUser()), request);

        verify(sessionRepository).touchActiveSession(
                eq(sessionId), eq(userId), any(OffsetDateTime.class));
        verify(sessionRepository, never()).save(session);
    }

    @Test
    void heartbeatRejectsInactiveSessionWhenAtomicUpdateMatchesNothing() {
        String accessToken = "access-token";
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UserSession session = studentSession(userId, sessionId, "refresh-token");

        when(request.getCookies()).thenReturn(new Cookie[]{new Cookie("access_token", accessToken)});
        when(jwtService.extractSessionId(accessToken)).thenReturn(sessionId.toString());
        when(sessionRepository.touchActiveSession(
                eq(sessionId), eq(userId), any(OffsetDateTime.class)))
                .thenReturn(0);

        assertThrows(
                com.fuzentrix.backend.exception.UnauthorizedException.class,
                () -> authService.recordActivity(new CustomUserDetails(session.getUser()), request)
        );
    }

    @Test
    void refreshUsesCoordinatedTokenPair() {
        String refreshToken = "submitted-refresh";
        RefreshTokenPair pair = new RefreshTokenPair("rotated-access", "rotated-refresh");
        when(request.getCookies()).thenReturn(new Cookie[]{new Cookie("refresh_token", refreshToken)});
        when(refreshRequestCoordinator.coordinate(
                eq(TokenHashUtil.hash(refreshToken)),
                any()
        )).thenReturn(pair);

        authService.refreshToken(request, response);

        verify(response).addHeader(
                eq("Set-Cookie"),
                org.mockito.ArgumentMatchers.contains("access_token=rotated-access")
        );
        verify(response).addHeader(
                eq("Set-Cookie"),
                org.mockito.ArgumentMatchers.contains("refresh_token=rotated-refresh")
        );
    }

    @Test
    void idleRefreshClearsCookiesBeforeReturningUnauthorized() {
        String refreshToken = "idle-refresh";
        when(request.getCookies()).thenReturn(new Cookie[]{new Cookie("refresh_token", refreshToken)});
        when(refreshRequestCoordinator.coordinate(anyString(), any()))
                .thenThrow(new SessionIdleTimeoutException());

        assertThrows(
                SessionIdleTimeoutException.class,
                () -> authService.refreshToken(request, response)
        );

        verify(response, org.mockito.Mockito.times(3)).addHeader(
                eq("Set-Cookie"),
                org.mockito.ArgumentMatchers.contains("Max-Age=0")
        );
    }

    private UserSession studentSession(UUID userId, UUID sessionId, String refreshToken) {
        Role studentRole = Role.builder()
                .id(1L)
                .name("STUDENT")
                .build();
        User user = User.builder()
                .id(userId)
                .email("student@example.com")
                .passwordHash("password-hash")
                .publicUserId("2506ABCD")
                .roles(Set.of(studentRole))
                .build();

        return UserSession.builder()
                .id(sessionId)
                .user(user)
                .refreshTokenHash(TokenHashUtil.hash(refreshToken))
                .expiresAt(OffsetDateTime.now().plusDays(1))
                .lastActivityAt(OffsetDateTime.now())
                .isRevoked(false)
                .build();
    }
}
