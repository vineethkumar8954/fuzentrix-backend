package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.JwtService;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserViewSessionServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtService jwtService;

    @Mock
    private AdminAuditLogService auditLogService;

    @Mock
    private HttpServletResponse response;

    private AdminUserViewSessionService service;

    @BeforeEach
    void setUp() {
        service = new AdminUserViewSessionService(userRepository, jwtService, auditLogService);
        ReflectionTestUtils.setField(service, "expirationMs", 1_800_000L);
        ReflectionTestUtils.setField(service, "cookieSecure", false);
    }

    @Test
    void startAndEndWriteDurableAuditEvents() {
        UUID actorId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User actor = user(actorId, "super@example.com", "SUPER_ADMIN");
        User target = user(targetId, "student@example.com", "STUDENT");
        CustomUserDetails actorDetails = new CustomUserDetails(actor);

        when(userRepository.findByIdWithAuthorities(targetId)).thenReturn(Optional.of(target));
        when(jwtService.generateImpersonationToken(
                anyMap(), eq(actorDetails), eq(1_800_000L)))
                .thenReturn("view-token");

        service.start(targetId, "Support investigation", actorDetails, "127.0.0.1", response);

        verify(auditLogService).log(
                eq(actorId),
                eq("USER_VIEW_STARTED"),
                eq("USER"),
                eq(targetId.toString()),
                anyMap(),
                eq("127.0.0.1")
        );

        CustomUserDetails impersonatingDetails = new CustomUserDetails(
                target,
                actor,
                "Support investigation",
                "STUDENT",
                "2026-07-24T12:00:00Z"
        );
        service.end(impersonatingDetails, "127.0.0.1", response);

        verify(auditLogService).log(
                eq(actorId),
                eq("USER_VIEW_ENDED"),
                eq("USER"),
                eq(targetId.toString()),
                anyMap(),
                eq("127.0.0.1")
        );
    }

    private User user(UUID id, String email, String roleName) {
        return User.builder()
                .id(id)
                .email(email)
                .passwordHash("hash")
                .roles(Set.of(Role.builder()
                        .name(roleName)
                        .permissions(Set.of())
                        .build()))
                .userPermissions(Set.of())
                .build();
    }
}
