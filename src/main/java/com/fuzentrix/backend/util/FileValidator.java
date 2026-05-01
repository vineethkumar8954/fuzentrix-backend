package com.fuzentrix.backend.util;

import com.fuzentrix.backend.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
public class FileValidator {

    private static final Map<String, Set<String>> ALLOWED_MIMES = Map.of(
            "video", Set.of("video/mp4", "video/webm", "video/quicktime"),
            "image", Set.of("image/jpeg", "image/png", "image/webp"),
            "document", Set.of("application/pdf"));

    private static final Set<String> ALL_ALLOWED_MIMES = ALLOWED_MIMES.values().stream()
            .flatMap(Set::stream).collect(Collectors.toUnmodifiableSet());

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "mp4", "webm", "mov", "jpg", "jpeg", "png", "webp", "pdf");

    private static final long MAX_VIDEO_SIZE = 5L * 1024 * 1024 * 1024; // 5 GB
    private static final long MAX_IMAGE_SIZE = 20L * 1024 * 1024; // 10 MB
    private static final long MAX_DOC_SIZE = 50L * 1024 * 1024; // 50 MB

    private final Tika tika = new Tika();

    public void validate(MultipartFile file) {
        String originalFilename = file.getOriginalFilename();
        log.trace("Validating file: name={} size={} contentType={}", originalFilename, file.getSize(),
                file.getContentType());

        String extension = getExtension(originalFilename);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BadRequestException("File extension not allowed: " + extension);
        }

        String declaredMime = file.getContentType();
        if (declaredMime == null || !ALL_ALLOWED_MIMES.contains(declaredMime)) {
            throw new BadRequestException("File type not allowed: " + declaredMime);
        }

        try {
            String detectedMime = tika.detect(file.getBytes(), originalFilename);
            log.debug("Tika detected MIME: {} for file: {}", detectedMime, originalFilename);
            if (!detectedMime.equals(declaredMime)) {
                throw new BadRequestException(
                        "File content does not match declared type (declared: "
                                + declaredMime + ", detected: " + detectedMime + ")");
            }
        } catch (IOException e) {
            log.error("Unable to read file bytes for magic-byte check: {}", originalFilename, e);
            throw new BadRequestException("Unable to read file for validation");
        }

        long size = file.getSize();
        if (declaredMime.startsWith("video/") && size > MAX_VIDEO_SIZE) {
            throw new BadRequestException("Video files must be under 5 GB");
        } else if (declaredMime.startsWith("image/") && size > MAX_IMAGE_SIZE) {
            throw new BadRequestException("Image files must be under 10 MB");
        } else if (size > MAX_DOC_SIZE) {
            throw new BadRequestException("Document files must be under 50 MB");
        }

        log.trace("File validation passed: {}", originalFilename);
    }

    public void validateQuizImage(MultipartFile file) {
        validate(file);

        String declaredMime = file.getContentType();
        if (!ALLOWED_MIMES.get("image").contains(declaredMime)) {
            throw new BadRequestException(
                    "Quiz images must be JPEG, PNG, or WebP (got: " + declaredMime + ")");
        }
    }

    private String getExtension(String filename) {
        if (filename == null)
            throw new BadRequestException("Filename is required");
        int dot = filename.lastIndexOf('.');
        return dot >= 0 ? filename.substring(dot + 1).toLowerCase() : "";
    }
}
