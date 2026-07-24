package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.response.admin.AdminUserViewSessionResponse;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.JwtService;
import com.fuzentrix.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import jakarta.servlet.http.HttpServletResponse;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminUserViewSessionService {

    public static final String USER_VIEW_COOKIE_NAME = "super_admin_view_token";

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final AdminAuditLogService auditLogService;

    @Value("${app.super-admin-access.expiration-ms:1800000}")
    private long expirationMs;

    @Value("${app.security.cookie.secure:false}")
    private boolean cookieSecure;

    public AdminUserViewSessionResponse start(
            UUID targetUserId,
            String purpose,
            CustomUserDetails actorDetails,
            String ipAddress,
            HttpServletResponse response
    ) {
        if (actorDetails == null || !actorDetails.hasRole("SUPER_ADMIN")) {
            throw new BadRequestException("Only SUPER_ADMIN can start user view sessions");
        }
        if (purpose == null || purpose.isBlank()) {
            throw new BadRequestException("Purpose is required");
        }

        User targetUser = userRepository.findByIdWithAuthorities(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Target user not found"));

        boolean targetIsSuperAdmin = targetUser.getRoles().stream()
                .anyMatch(role -> "SUPER_ADMIN".equals(role.getName()));
        if (targetIsSuperAdmin) {
            throw new BadRequestException("Super admin accounts cannot be viewed through this feature");
        }

        String targetRole = targetUser.getRoles().stream()
                .map(role -> role.getName())
                .sorted()
                .findFirst()
                .orElse("USER");

        String startedAt = OffsetDateTime.now().toString();
        Map<String, Object> claims = new HashMap<>();
        claims.put("actorUserId", actorDetails.getActorId().toString());
        claims.put("targetUserId", targetUser.getId().toString());
        claims.put("purpose", purpose.trim());
        claims.put("targetRole", targetRole);
        claims.put("startedAt", startedAt);

        String token = jwtService.generateImpersonationToken(claims, actorDetails, expirationMs);
        auditLogService.log(
                actorDetails.getActorId(),
                "USER_VIEW_STARTED",
                "USER",
                targetUser.getId().toString(),
                Map.of(
                        "purpose", purpose.trim(),
                        "targetRole", targetRole,
                        "startedAt", startedAt
                ),
                ipAddress
        );

        ResponseCookie cookie = ResponseCookie.from(USER_VIEW_COOKIE_NAME, token)
                .httpOnly(true)
                .secure(cookieSecure)
                .path("/")
                .maxAge(expirationMs / 1000)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        return AdminUserViewSessionResponse.builder()
                .actorUserId(actorDetails.getActorId())
                .targetUserId(targetUser.getId())
                .targetEmail(targetUser.getEmail())
                .targetRole(targetRole)
                .purpose(purpose.trim())
                .expiresInMs(expirationMs)
                .build();
    }

    public void end(
            CustomUserDetails actorDetails,
            String ipAddress,
            HttpServletResponse response
    ) {
        if (actorDetails != null && actorDetails.isImpersonating()) {
            Map<String, Object> metadata = new HashMap<>();
            if (actorDetails.getImpersonationPurpose() != null) {
                metadata.put("purpose", actorDetails.getImpersonationPurpose());
            }
            if (actorDetails.getImpersonationTargetRole() != null) {
                metadata.put("targetRole", actorDetails.getImpersonationTargetRole());
            }
            if (actorDetails.getImpersonationStartedAt() != null) {
                metadata.put("startedAt", actorDetails.getImpersonationStartedAt());
            }

            auditLogService.log(
                    actorDetails.getActorId(),
                    "USER_VIEW_ENDED",
                    "USER",
                    actorDetails.getId().toString(),
                    metadata,
                    ipAddress
            );
        }

        ResponseCookie cookie = ResponseCookie.from(USER_VIEW_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .path("/")
                .maxAge(0)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
