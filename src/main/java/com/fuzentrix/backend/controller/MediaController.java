package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.StorageService;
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

import java.io.InputStream;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/media")
@RequiredArgsConstructor
@Slf4j
public class MediaController {

    private final StorageService storageService;
    private final S3KeyGenerator s3KeyGenerator;
    private final CourseAuthorizationHelper courseAuthHelper;
    private final EnrollmentRepository enrollmentRepository;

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
