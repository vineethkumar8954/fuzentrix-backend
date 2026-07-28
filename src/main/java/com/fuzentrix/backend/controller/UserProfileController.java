package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.dto.request.UpdateProfileRequest;
import com.fuzentrix.backend.dto.response.ProfileResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.UserProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/profile")
@RequiredArgsConstructor
@Tag(name = "Profile", description = "Current user's own profile: view, update, and avatar upload")
public class UserProfileController {

    private final UserProfileService userProfileService;

    @Operation(summary = "Get my profile", description = "Returns the current user's profile.")
    @ApiResponse(responseCode = "200", description = "Profile returned")
    @GetMapping("/me")
    public ResponseEntity<ProfileResponse> getMyProfile(
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        return ResponseEntity.ok(
            userProfileService.getProfile(userDetails.getUser().getId())
        );
    }

    @Operation(summary = "Update my profile", description = "Full replacement of the current user's profile fields.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Profile updated"),
        @ApiResponse(responseCode = "400", description = "Validation error")
    })
    @PutMapping("/me")
    public ResponseEntity<ProfileResponse> updateMyProfile(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestBody @Valid UpdateProfileRequest request) {
        return ResponseEntity.ok(
                userProfileService.updateProfile(userDetails.getUser().getId(), request)
        );
    }

    @Operation(summary = "Patch my profile", description = "Partial update of the current user's profile fields.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Profile updated"),
        @ApiResponse(responseCode = "400", description = "Validation error")
    })
    @PatchMapping("/me")
    public ResponseEntity<ProfileResponse> patchMyProfile(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestBody @Valid UpdateProfileRequest request) {
        return ResponseEntity.ok(
                userProfileService.updateProfile(userDetails.getUser().getId(), request)
        );
    }

    @Operation(summary = "Upload avatar", description = "Replaces the current user's avatar with the uploaded image.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Avatar updated"),
        @ApiResponse(responseCode = "400", description = "Invalid file type or size")
    })
    @PutMapping("/me/avatar")
    public ResponseEntity<ProfileResponse> updateMyAvatar(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(
                userProfileService.updateAvatar(userDetails.getUser().getId(), file)
        );
    }
}
