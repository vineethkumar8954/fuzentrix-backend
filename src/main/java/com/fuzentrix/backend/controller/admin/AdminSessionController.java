package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.response.admin.AdminSessionResponse;
import com.fuzentrix.backend.dto.common.ApiResult;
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
public class AdminSessionController {

    private final AdminSessionService sessionService;
    private final AdminPrincipalHelper principalHelper;

    @GetMapping("/users/{userId}/sessions")
    public ResponseEntity<ApiResult<List<AdminSessionResponse>>> listSessions(
            @PathVariable UUID userId) {

        return ResponseEntity.ok(ApiResult.ok(sessionService.listSessionsForUser(userId)));
    }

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
