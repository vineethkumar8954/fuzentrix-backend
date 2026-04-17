package com.fuzentrix.backend.util;

import com.fuzentrix.backend.exception.BadRequestException;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

@Component
public class S3KeyGenerator {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
        "mp4", "webm", "mov", "jpg", "jpeg", "png", "webp", "pdf"
    );

    // --- Key generation (server-side only, never from user input) ---

    public String generateKey(UUID courseId, String mimeType, String originalFilename) {
        String ext = validateAndGetExtension(originalFilename);
        String folder = categorizeMime(mimeType);  // "videos", "images", or "resources"
        return String.format("courses/%s/%s/%s.%s", courseId, folder, UUID.randomUUID(), ext);
    }

    public String generateQuizImageKey(UUID courseId, String originalFilename) {
        String ext = validateAndGetExtension(originalFilename);
        return String.format("courses/%s/quiz-images/%s.%s", courseId, UUID.randomUUID(), ext);
    }

    // --- Key validation (for any user-supplied S3 key) ---

    /**
     * Validates that a user-supplied S3 key is safe and scoped to the given course.
     * Used when accepting thumbnailImgKey, attachedImageS3Key from request bodies.
     *
     * Checks:
     * 1. No path traversal sequences ("..", "//", "\")
     * 2. Starts with "courses/{courseId}/" (prevents cross-course access)
     * 3. Extension is in the allowlist
     * 4. Matches structure: courses/{id}/{subfolder}/{uuid}.{ext}
     *    Allowed subfolders: videos, images, resources, quiz-images
     */
    public void validateS3Key(String s3Key, UUID courseId) {
        if (s3Key == null || s3Key.isBlank()) {
            throw new BadRequestException("S3 key must not be empty");
        }

        if (s3Key.contains("..") || s3Key.contains("//") || s3Key.contains("\\")) {
            throw new BadRequestException("Invalid S3 key: path traversal detected");
        }

        String expectedPrefix = "courses/" + courseId + "/";
        if (!s3Key.startsWith(expectedPrefix)) {
            throw new BadRequestException("S3 key does not belong to this course");
        }

        String ext = getExtension(s3Key);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BadRequestException("S3 key has disallowed extension: " + ext);
        }

        // Must match: courses/{id}/{subfolder}/{uuid}.{ext}
        String afterPrefix = s3Key.substring(expectedPrefix.length());
        if (!afterPrefix.matches("(videos|images|resources|quiz-images)/[a-f0-9\\-]+\\.[a-z0-9]+")) {
            throw new BadRequestException("S3 key does not match expected structure");
        }
    }

    // --- Internal helpers ---

    private String categorizeMime(String mimeType) {
        if (mimeType.startsWith("video/")) return "videos";
        if (mimeType.startsWith("image/")) return "images";
        return "resources";
    }

    private String validateAndGetExtension(String filename) {
        String ext = getExtension(filename);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BadRequestException("File extension not allowed: " + ext);
        }
        return ext;
    }

    private String getExtension(String filename) {
        if (filename == null) return "";
        int dot = filename.lastIndexOf('.');
        return dot >= 0 ? filename.substring(dot + 1).toLowerCase() : "";
    }
}
