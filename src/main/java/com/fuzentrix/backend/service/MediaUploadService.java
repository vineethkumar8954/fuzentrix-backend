package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@Service
@Slf4j
public class MediaUploadService {

    private final StorageService storageService;
    private final MediaAssetRepository mediaAssetRepository;
    private final S3KeyGenerator s3KeyGenerator;

    // Self-injection: forces calls to uploadWithRetry() to go through the Spring proxy,
    // so the @Retryable AOP interceptor is active on the background thread.
    @Lazy
    @Autowired
    private MediaUploadService self;

    public MediaUploadService(StorageService storageService, MediaAssetRepository mediaAssetRepository,
                              S3KeyGenerator s3KeyGenerator) {
        this.storageService = storageService;
        this.mediaAssetRepository = mediaAssetRepository;
        this.s3KeyGenerator = s3KeyGenerator;
    }

    /**
     * Builds and persists the MediaAsset record, writes the file to a temp path,
     * then dispatches the async S3 upload. Returns the saved asset so the caller
     * can build its response without knowing the internals.
     */
    public MediaAsset acceptUpload(UUID courseId, UUID uploadedBy, MultipartFile file) {
        UUID publicId = UUID.randomUUID();
        String s3Key = s3KeyGenerator.generateKeyForAsset(courseId, file.getContentType(),
                file.getOriginalFilename(), publicId);

        MediaAsset asset = MediaAsset.builder()
                .publicId(publicId)
                .courseId(courseId)
                .uploadedBy(uploadedBy)
                .originalFilename(file.getOriginalFilename())
                .s3Key(s3Key)
                .mimeType(file.getContentType())
                .fileSizeBytes(file.getSize())
                .build();
        asset = mediaAssetRepository.save(asset);

        Path tempFile;
        try {
            tempFile = Files.createTempFile("media-upload-", "-" + asset.getId());
            file.transferTo(tempFile);
        } catch (IOException e) {
            throw new BadRequestException("Unable to read uploaded file");
        }

        log.info("Accepted upload for asset publicId={} courseId={} size={}", publicId, courseId, file.getSize());
        self.processUpload(asset.getId(), tempFile, s3Key, file.getContentType(), file.getSize());

        return asset;
    }

    /**
     * Entry point called by the controller after saving the media_assets row.
     * Dispatches to the thread pool via @Async, then calls self.uploadWithRetry()
     * through the proxy so @Retryable is active inside the async thread.
     * The temp file is always deleted in the finally block regardless of outcome.
     *
     * @param mediaAssetId  the already-persisted media_assets row ID
     * @param tempFile      temp file on disk — avoids holding the entire file in heap
     * @param s3Key         the generated S3 key
     * @param contentType   validated MIME type
     * @param fileSize      file size in bytes
     */
    @Async("mediaUploadExecutor")
    public void processUpload(Long mediaAssetId, Path tempFile, String s3Key,
                              String contentType, long fileSize) {
        try {
            self.uploadWithRetry(mediaAssetId, tempFile, s3Key, contentType, fileSize);
        } catch (Exception e) {
            log.error("Unexpected error in processUpload for asset {}: {}", mediaAssetId, e.getMessage(), e);
        } finally {
            try { Files.deleteIfExists(tempFile); } catch (IOException ignored) {}
        }
    }

    /**
     * Retryable upload method — called via self-injection proxy.
     * 3 attempts with exponential backoff: 2s → 4s → 8s.
     * On success: updates upload_status = READY.
     * On permanent failure: @Recover handles it.
     *
     * MUST be called via self.uploadWithRetry() — direct call bypasses AOP proxy.
     */
    @Retryable(retryFor = Exception.class, maxAttempts = 3,
               backoff = @Backoff(delay = 2000, multiplier = 2))
    public void uploadWithRetry(Long mediaAssetId, Path tempFile, String s3Key,
                                String contentType, long fileSize) throws IOException {
        try (InputStream stream = Files.newInputStream(tempFile)) {
            storageService.uploadStream(s3Key, stream, fileSize, contentType);
        }

        MediaAsset asset = mediaAssetRepository.findById(mediaAssetId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));
        asset.setUploadStatus(UploadStatus.READY);
        asset.setFileSizeBytes(fileSize);
        asset.setMimeType(contentType);
        mediaAssetRepository.save(asset);

        log.info("Media asset {} uploaded successfully to {}", mediaAssetId, s3Key);
    }

    /**
     * Called automatically after all 3 retry attempts are exhausted.
     * Signature must match uploadWithRetry — same parameters, plus the exception as first param.
     */
    @Recover
    public void handleUploadFailure(Exception e, Long mediaAssetId, Path tempFile,
                                    String s3Key, String contentType, long fileSize) {
        log.error("Upload permanently failed for media asset {} after 3 attempts: {}",
                  mediaAssetId, e.getMessage(), e);

        mediaAssetRepository.findById(mediaAssetId).ifPresent(asset -> {
            asset.setUploadStatus(UploadStatus.FAILED);
            asset.setFailureReason(e.getMessage());
            mediaAssetRepository.save(asset);
        });
    }
}
