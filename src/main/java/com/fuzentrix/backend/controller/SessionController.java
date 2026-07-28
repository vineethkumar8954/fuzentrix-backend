package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/session")
@RequiredArgsConstructor
@Tag(name = "Session", description = "Session activity management for authenticated users")
public class SessionController {

    private final AuthService authService;

    @Operation(summary = "Session heartbeat", description = "Updates last_activity_at for the current session to prevent idle timeout. Call periodically from the frontend while the user is active.")
    @ApiResponse(responseCode = "204", description = "Activity recorded")
    @PostMapping("/heartbeat")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> heartbeat(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest request
    ) {
        authService.recordActivity(currentUser, request);
        return ResponseEntity.noContent().build();
    }
}
