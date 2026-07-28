package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.response.admin.AdminSessionResponse;
import com.fuzentrix.backend.dto.common.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.admin.AdminSessionService;
import com.fuzentrix.backend.util.AdminPrincipalHelper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('USER_MANAGE')")
@Tag(name = "Admin - Sessions", description = "Admin session management: list and revoke active sessions for any user")
public class AdminSessionController {

    private final AdminSessionService sessionService;
    private final AdminPrincipalHelper principalHelper;

    @Operation(summary = "List user sessions", description = "Returns all active sessions for a given user.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Sessions returned"),
        @ApiResponse(responseCode = "404", description = "User not found")
    })
    @GetMapping("/users/{userId}/sessions")
    public ResponseEntity<ApiResult<List<AdminSessionResponse>>> listSessions(
            @PathVariable UUID userId) {

        return ResponseEntity.ok(ApiResult.ok(sessionService.listSessionsForUser(userId)));
    }

    @Operation(summary = "Revoke session", description = "Immediately invalidates a single session. SUPER_ADMIN can revoke any session; others can only revoke their own users' sessions.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Session revoked"),
        @ApiResponse(responseCode = "403", description = "Insufficient authority"),
        @ApiResponse(responseCode = "404", description = "Session not found")
    })
    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<ApiResult<Void>> revokeSession(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        boolean isSuperAdmin = principalHelper.isSuperAdmin(authentication);
        sessionService.revokeSession(sessionId, principalHelper.getActorId(authentication), isSuperAdmin, ip);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Session revoked").build());
    }

    @Operation(summary = "Revoke all user sessions", description = "Invalidates all active sessions for a user. Useful for account suspension or security incidents. Audit-logged.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Sessions revoked — count returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient authority"),
        @ApiResponse(responseCode = "404", description = "User not found")
    })
    @DeleteMapping("/users/{userId}/sessions")
    public ResponseEntity<ApiResult<Map<String, Integer>>> revokeAllSessions(
            @PathVariable UUID userId,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        String ip = principalHelper.getIpAddress(httpRequest);
        boolean isSuperAdmin = principalHelper.isSuperAdmin(authentication);
        int count = sessionService.revokeAllSessionsForUser(userId, principalHelper.getActorId(authentication), isSuperAdmin, ip);
        return ResponseEntity.ok(ApiResult.ok(Map.of("revokedCount", count)));
    }
}
