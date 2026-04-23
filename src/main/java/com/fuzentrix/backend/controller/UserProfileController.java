package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.dto.ProfileDto;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.UserProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/profile")
@RequiredArgsConstructor
public class UserProfileController {

    private final UserProfileService userProfileService;

    @GetMapping("/me")
    public ResponseEntity<ProfileDto.ProfileResponse> getMyProfile(
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(
            userProfileService.getProfile(userDetails.getUser().getId())
        );
    }

    @PutMapping("/me")
    public ResponseEntity<Void> updateMyProfile(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestBody ProfileDto.UpdateProfileRequest request) {
        userProfileService.updateProfile(userDetails.getUser().getId(), request);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/me/avatar")
    public ResponseEntity<Void> updateMyAvatar(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestParam("file") MultipartFile file) {
        userProfileService.updateAvatar(userDetails.getUser().getId(), file);
        return ResponseEntity.ok().build();
    }
}
