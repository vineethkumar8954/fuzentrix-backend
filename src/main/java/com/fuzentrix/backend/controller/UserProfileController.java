package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.dto.request.UpdateProfileRequest;
import com.fuzentrix.backend.dto.response.ProfileResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.UserProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/profile")
@RequiredArgsConstructor
public class UserProfileController {

    private final UserProfileService userProfileService;

    @GetMapping("/me")
    public ResponseEntity<ProfileResponse> getMyProfile(
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(
            userProfileService.getProfile(userDetails.getUser().getId())
        );
    }

    @PutMapping("/me")
    public ResponseEntity<ProfileResponse> updateMyProfile(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestBody @Valid UpdateProfileRequest request) {
        return ResponseEntity.ok(
                userProfileService.updateProfile(userDetails.getUser().getId(), request)
        );
    }

    @PatchMapping("/me")
    public ResponseEntity<ProfileResponse> patchMyProfile(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestBody @Valid UpdateProfileRequest request) {
        return ResponseEntity.ok(
                userProfileService.updateProfile(userDetails.getUser().getId(), request)
        );
    }

    @PutMapping("/me/avatar")
    public ResponseEntity<ProfileResponse> updateMyAvatar(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(
                userProfileService.updateAvatar(userDetails.getUser().getId(), file)
        );
    }
}
