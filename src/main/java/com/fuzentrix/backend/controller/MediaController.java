package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.StorageService;
import com.fuzentrix.backend.service.media.StreamTokenService;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/media")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Media", description = "Authenticated media streaming: file proxy for instructors/students and HLS proxy for video playback")
public class MediaController {

    private final StorageService storageService;
    private final S3KeyGenerator s3KeyGenerator;
    private final CourseAuthorizationHelper courseAuthHelper;
    private final EnrollmentRepository enrollmentRepository;
    private final StreamTokenService streamTokenService;

    @Operation(summary = "Stream file", description = "Streams an S3 file to the caller. Instructors must own the course; students must be enrolled. Used for PDF, image, and video previews.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "File stream returned"),
        @ApiResponse(responseCode = "400", description = "Invalid file key"),
        @ApiResponse(responseCode = "403", description = "Not authorized to access this file")
    })
    @GetMapping("/stream-url")
    @PreAuthorize("hasAuthority('COURSE_MANAGE') or hasAuthority('VIEW_COURSE')")
    public ResponseEntity<StreamingResponseBody> streamFile(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestParam String fileKey) {

        // Key format is always courses/{courseId}/... — extract courseId before any other check
        String[] parts = fileKey.split("/");
        if (parts.length < 3 || !"courses".equals(parts[0])) {
            throw new BadRequestException("Invalid file key");
        }
        UUID courseId;
        try {
            courseId = UUID.fromString(parts[1]);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid file key");
        }

        // Validates structure, extension, and path traversal — throws BadRequestException on failure
        s3KeyGenerator.validateS3Key(fileKey, courseId);

        UUID userId = currentUser.getId();
        boolean isCourseManager = currentUser.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("COURSE_MANAGE"));

        if (isCourseManager) {
            // Verifies caller owns the course (or is admin)
            courseAuthHelper.loadAndAuthorize(courseId, userId);
        } else {
            enrollmentRepository.findByUserIdAndCourseId(userId, courseId)
                    .filter(e -> e.getStatus() != EnrollmentStatus.REVOKED)
                    .orElseThrow(() -> new AccessDeniedException("Not enrolled in this course"));
        }

        InputStream stream = storageService.getObjectStream(fileKey);
        StreamingResponseBody body = outputStream -> {
            try (stream) {
                stream.transferTo(outputStream);
            }
        };

        log.debug("Streaming key={} userId={}", fileKey, userId);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, detectContentType(fileKey))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .body(body);
    }

    @Operation(summary = "Stream HLS segment", description = "Proxies HLS manifest and TS segments via a signed token. Called by the video player — not invoked directly.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "HLS content returned"),
        @ApiResponse(responseCode = "400", description = "Invalid key or asset mismatch"),
        @ApiResponse(responseCode = "403", description = "Invalid or expired stream token")
    })
    @GetMapping("/hls")
    public ResponseEntity<StreamingResponseBody> streamHls(
            @RequestParam String key,
            @RequestParam UUID assetId,
            @RequestParam("exp") long expiry,
            @RequestParam String token) {

        validateHlsAccess(key, assetId, expiry, token);

        InputStream stream = storageService.getObjectStream(key);
        if (key.toLowerCase().endsWith(".m3u8")) {
            StreamingResponseBody body = outputStream -> {
                try (stream) {
                    String playlist = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    outputStream.write(rewritePlaylist(playlist, key, assetId, expiry, token)
                            .getBytes(StandardCharsets.UTF_8));
                }
            };
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, detectContentType(key))
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                    .body(body);
        }

        StreamingResponseBody body = outputStream -> {
            try (stream) {
                stream.transferTo(outputStream);
            }
        };
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, detectContentType(key))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .body(body);
    }

    private void validateHlsAccess(String key, UUID assetId, long expiry, String token) {
        UUID courseId = extractCourseId(key);
        s3KeyGenerator.validateS3Key(key, courseId);
        if (!key.contains("/videos/hls/" + assetId + "/")) {
            throw new BadRequestException("HLS key does not belong to the requested asset");
        }
        if (!streamTokenService.validate(assetId, token, expiry)) {
            throw new AccessDeniedException("Invalid or expired stream token");
        }
    }

    private UUID extractCourseId(String key) {
        String[] parts = key.split("/");
        if (parts.length < 3 || !"courses".equals(parts[0])) {
            throw new BadRequestException("Invalid file key");
        }
        try {
            return UUID.fromString(parts[1]);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid file key");
        }
    }

    private String rewritePlaylist(String playlist, String playlistKey, UUID assetId, long expiry, String token) {
        String parent = playlistKey.substring(0, playlistKey.lastIndexOf('/') + 1);
        StringBuilder rewritten = new StringBuilder(playlist.length() + 256);
        for (String line : playlist.split("\\R", -1)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                rewritten.append(line).append('\n');
                continue;
            }
            String childKey = resolvePlaylistKey(parent, trimmed);
            rewritten.append(buildHlsProxyUrl(childKey, assetId, expiry, token)).append('\n');
        }
        return rewritten.toString();
    }

    private String resolvePlaylistKey(String parent, String reference) {
        if (reference.startsWith("http://") || reference.startsWith("https://")) {
            throw new BadRequestException("Absolute HLS references are not supported by the local proxy");
        }
        return parent + reference;
    }

    private String buildHlsProxyUrl(String key, UUID assetId, long expiry, String token) {
        return "/api/v1/media/hls?key=" + encode(key)
                + "&assetId=" + assetId
                + "&exp=" + expiry
                + "&token=" + encode(token);
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String detectContentType(String key) {
        String lower = key.toLowerCase();
        if (lower.endsWith(".pdf"))                          return "application/pdf";
        if (lower.endsWith(".png"))                          return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp"))                         return "image/webp";
        if (lower.endsWith(".mp4"))                          return "video/mp4";
        if (lower.endsWith(".webm"))                         return "video/webm";
        if (lower.endsWith(".mov"))                          return "video/quicktime";
        if (lower.endsWith(".m3u8"))                         return "application/vnd.apple.mpegurl";
        if (lower.endsWith(".ts"))                           return "video/mp2t";
        return "application/octet-stream";
    }
}
