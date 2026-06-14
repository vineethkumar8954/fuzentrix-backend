package com.fuzentrix.backend.util;

import com.fuzentrix.backend.exception.BadRequestException;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

@Component
public class S3KeyGenerator {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
        "mp4", "webm", "mov", "jpg", "jpeg", "png", "webp", "pdf", "m3u8", "ts"
    );

    public String generateKey(UUID courseId, String mimeType, String originalFilename) {
        String ext = validateAndGetExtension(originalFilename);
        String folder = categorizeMime(mimeType);
        return String.format("courses/%s/%s/%s.%s", courseId, folder, UUID.randomUUID(), ext);
    }

    public String generateKeyForAsset(UUID courseId, String mimeType, String originalFilename, UUID assetId) {
        String ext = validateAndGetExtension(originalFilename);
        String folder = categorizeMime(mimeType);
        return String.format("courses/%s/%s/%s.%s", courseId, folder, assetId, ext);
    }

    public String generateRawVideoKey(UUID courseId, UUID assetId, String originalFilename) {
        String ext = validateAndGetExtension(originalFilename);
        if (!Set.of("mp4", "webm", "mov").contains(ext)) {
            throw new BadRequestException("Video extension not allowed: " + ext);
        }
        return String.format("courses/%s/videos/raw/%s.%s", courseId, assetId, ext);
    }

    public String generateHlsPrefix(UUID courseId, UUID assetId) {
        return String.format("courses/%s/videos/hls/%s/", courseId, assetId);
    }

    public String generateQuizImageKey(UUID courseId, String originalFilename) {
        String ext = validateAndGetExtension(originalFilename);
        return String.format("courses/%s/quiz-images/%s.%s", courseId, UUID.randomUUID(), ext);
    }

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

        String afterPrefix = s3Key.substring(expectedPrefix.length());

        boolean standardPath = afterPrefix.matches(
            "(videos|images|resources|quiz-images)/[a-f0-9\\-]+\\.[a-z0-9]+"
        );
        boolean rawPath = afterPrefix.matches("videos/raw/[a-f0-9\\-]+\\.(mp4|webm|mov)");
        boolean hlsPath = afterPrefix.matches("videos/hls/[a-f0-9\\-]+/([a-zA-Z0-9_%\\-]+/)?[a-zA-Z0-9_%\\-]+\\.(m3u8|ts)");

        if (!standardPath && !rawPath && !hlsPath) {
            throw new BadRequestException("S3 key does not match expected structure");
        }
    }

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
