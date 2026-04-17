package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class MediaUploadService {

    private final StorageService storageService;
    private final MediaAssetRepository mediaAssetRepository;

    // Self-injection: forces calls to uploadWithRetry() to go through the Spring proxy,
    // so the @Retryable AOP interceptor is active on the background thread.
    @Autowired
    private MediaUploadService self;

    public MediaUploadService(StorageService storageService, MediaAssetRepository mediaAssetRepository) {
        this.storageService = storageService;
        this.mediaAssetRepository = mediaAssetRepository;
    }

    /**
     * Entry point called by the controller after saving the media_assets row.
     * Dispatches to the thread pool via @Async, then calls self.uploadWithRetry()
     * through the proxy so @Retryable is active inside the async thread.
     *
     * @param mediaAssetId  the already-persisted media_assets row ID
     * @param fileBytes     copy of the file content (MultipartFile bytes copied before this call)
     * @param s3Key         the generated S3 key
     * @param contentType   validated MIME type
     * @param fileSize      file size in bytes
     */
    @Async("mediaUploadExecutor")
    public void processUpload(Long mediaAssetId, byte[] fileBytes, String s3Key,
                              String contentType, long fileSize) {
        try {
            self.uploadWithRetry(mediaAssetId, fileBytes, s3Key, contentType, fileSize);
        } catch (Exception e) {
            // @Recover on uploadWithRetry handles persistent failures after retries.
            // This catch is a last-resort safety net for unexpected errors not caught by @Recover.
            log.error("Unexpected error in processUpload for asset {}: {}", mediaAssetId, e.getMessage(), e);
        }
    }

    /**
     * Retryable upload method — called via self-injection proxy.
     * 3 attempts with exponential backoff: 2s → 4s → 8s.
     * On success: updates upload_status = SUCCESS.
     * On permanent failure: @Recover handles it.
     *
     * MUST be called via self.uploadWithRetry() — direct call bypasses AOP proxy.
     */
    @Retryable(retryFor = Exception.class, maxAttempts = 3,
               backoff = @Backoff(delay = 2000, multiplier = 2))
    public void uploadWithRetry(Long mediaAssetId, byte[] fileBytes, String s3Key,
                                String contentType, long fileSize) {
        storageService.uploadBytes(s3Key, fileBytes, contentType);

        MediaAsset asset = mediaAssetRepository.findById(mediaAssetId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));
        asset.setUploadStatus(UploadStatus.SUCCESS);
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
    public void handleUploadFailure(Exception e, Long mediaAssetId, byte[] fileBytes,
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
