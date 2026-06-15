package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserSession;
import com.fuzentrix.backend.repository.RoleRepository;
import com.fuzentrix.backend.repository.UserProfileRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.repository.UserSessionRepository;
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

import static org.junit.jupiter.api.Assertions.assertTrue;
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
                .isRevoked(false)
                .build();
    }
}
