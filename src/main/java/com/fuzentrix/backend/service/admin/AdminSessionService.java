package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.response.admin.AdminSessionResponse;
import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserSession;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.repository.UserSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminSessionService {

    private final UserSessionRepository sessionRepository;
    private final UserRepository userRepository;
    private final AdminAuditLogService auditLogService;

    private static final Set<String> ADMIN_LEVEL_ROLES = Set.of("ADMIN", "SUPER_ADMIN");

    @Transactional(readOnly = true)
    public List<AdminSessionResponse> listSessionsForUser(UUID userId) {
        userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        OffsetDateTime now = OffsetDateTime.now();
        return sessionRepository.findByUser_IdOrderByCreatedAtDesc(userId).stream()
                .map(s -> toResponse(s, now))
                .collect(Collectors.toList());
    }

    @Transactional
    public void revokeSession(UUID sessionId, UUID actorId, boolean isSuperAdmin, String ipAddress) {
        UserSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session not found"));

        User targetUser = session.getUser();
        boolean targetIsAdmin = targetUser.getRoles().stream()
                .map(Role::getName)
                .anyMatch(ADMIN_LEVEL_ROLES::contains);

        if (targetIsAdmin && !isSuperAdmin) {
            throw new AccessDeniedException("SUPER_ADMIN required to revoke sessions for ADMIN or SUPER_ADMIN users");
        }

        if (Boolean.TRUE.equals(session.getIsRevoked())) {
            return;
        }

        session.setIsRevoked(true);
        sessionRepository.save(session);

        auditLogService.log(actorId, "SESSION_REVOKED", "SESSION", sessionId.toString(),
                Map.of("targetUserId", targetUser.getId().toString()), ipAddress);
    }

    @Transactional
    public int revokeAllSessionsForUser(UUID userId, UUID actorId, boolean isSuperAdmin, String ipAddress) {
        User targetUser = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        boolean targetIsAdmin = targetUser.getRoles().stream()
                .map(Role::getName)
                .anyMatch(ADMIN_LEVEL_ROLES::contains);

        if (targetIsAdmin && !isSuperAdmin) {
            throw new AccessDeniedException("SUPER_ADMIN required to revoke sessions for ADMIN or SUPER_ADMIN users");
        }

        int count = sessionRepository.revokeAllActiveSessionsForUser(userId, OffsetDateTime.now());

        if (count > 0) {
            auditLogService.log(actorId, "SESSION_ALL_REVOKED", "SESSION", userId.toString(),
                    Map.of("count", count), ipAddress);
        }

        return count;
    }

    private AdminSessionResponse toResponse(UserSession s, OffsetDateTime now) {
        boolean isExpired = s.getExpiresAt() != null && s.getExpiresAt().isBefore(now);
        boolean isActive = !Boolean.TRUE.equals(s.getIsRevoked()) && !isExpired;
        return AdminSessionResponse.builder()
                .sessionId(s.getId())
                .userId(s.getUser().getId())
                .deviceInfo(s.getDeviceInfo())
                .ipAddress(s.getIpAddress())
                .isRevoked(s.getIsRevoked())
                .expiresAt(s.getExpiresAt())
                .createdAt(s.getCreatedAt())
                .updatedAt(s.getUpdatedAt())
                .isExpired(isExpired)
                .isActive(isActive)
                .build();
    }
}
