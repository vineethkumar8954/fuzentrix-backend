package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.dto.ProfileDto;
import com.fuzentrix.backend.service.UserProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/profiles")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminProfileController {

    private final UserProfileService userProfileService;

    @GetMapping("/{userId}")
    public ResponseEntity<ProfileDto.ProfileResponse> getProfile(@PathVariable UUID userId) {
        return ResponseEntity.ok(userProfileService.getProfile(userId));
    }

    @PutMapping("/{userId}")
    public ResponseEntity<Void> updateProfile(
            @PathVariable UUID userId,
            @RequestBody ProfileDto.UpdateProfileRequest request
    ) {
        userProfileService.updateProfile(userId, request);
        return ResponseEntity.ok().build();
    }
}
