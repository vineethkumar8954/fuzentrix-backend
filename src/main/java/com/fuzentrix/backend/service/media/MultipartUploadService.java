package com.fuzentrix.backend.service.media;

import com.fuzentrix.backend.dto.request.CompleteUploadRequest;
import com.fuzentrix.backend.dto.request.InitiateUploadRequest;
import com.fuzentrix.backend.dto.response.CompleteUploadResponse;
import com.fuzentrix.backend.dto.response.InitiateUploadResponse;
import com.fuzentrix.backend.dto.response.ProcessResponse;
import com.fuzentrix.backend.dto.response.SignPartResponse;
import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.service.StorageService;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class MultipartUploadService {

    @Value("${video.default-part-size-bytes:16777216}")
    private long defaultPartSizeBytes;

    @Value("${video.min-part-size-bytes:5242880}")
    private long minPartSizeBytes;

    private final MediaAssetRepository mediaAssetRepository;
    private final StorageService storage;
    private final S3KeyGenerator s3KeyGenerator;

    // ── Initiate ──────────────────────────────────────────────────────────────

    @Transactional
    public InitiateUploadResponse initiate(UUID courseId, UUID uploadedBy, InitiateUploadRequest req) {
        long partSize = req.getPartSizeBytes() != null ? req.getPartSizeBytes() : defaultPartSizeBytes;
        if (partSize < minPartSizeBytes) {
            throw new BadRequestException("partSizeBytes must be at least 5 MiB");
        }

        UUID assetId = UUID.randomUUID();
        String s3Key = s3KeyGenerator.generateRawVideoKey(courseId, assetId, req.getFilename());

        StorageService.MultipartInit init = storage.initiateMultipartUpload(s3Key, req.getMimeType());

        MediaAsset asset = MediaAsset.builder()
                .publicId(assetId)
                .courseId(courseId)
                .uploadedBy(uploadedBy)
                .originalFilename(req.getFilename())
                .s3Key(s3Key)
                .mimeType(req.getMimeType())
                .fileSizeBytes(req.getFileSizeBytes())
                .uploadId(init.uploadId())
                .uploadStatus(UploadStatus.UPLOADING)
                .build();
        mediaAssetRepository.save(asset);

        int totalParts = (int) Math.ceil((double) req.getFileSizeBytes() / partSize);

        log.info("Initiated multipart upload publicId={} courseId={} parts={}", assetId, courseId, totalParts);

        return InitiateUploadResponse.builder()
                .publicId(assetId)
                .uploadId(init.uploadId())
                .s3Key(s3Key)
                .totalParts(totalParts)
                .build();
    }

    // ── Sign part ─────────────────────────────────────────────────────────────

    public SignPartResponse signPart(UUID courseId, UUID publicId, int partNumber) {
        if (partNumber < 1 || partNumber > 10_000) {
            throw new BadRequestException("partNumber must be between 1 and 10000");
        }
        MediaAsset asset = loadAsset(publicId, courseId);
        assertStatus(asset, UploadStatus.UPLOADING, "sign part");

        String url = storage.presignUploadPart(
                asset.getS3Key(), asset.getUploadId(), partNumber, Duration.ofHours(1));

        log.debug("Signed part {} for publicId={}", partNumber, publicId);

        return SignPartResponse.builder()
                .url(url)
                .expiresInSeconds(3600)
                .build();
    }

    // ── Complete ──────────────────────────────────────────────────────────────

    @Transactional
    public CompleteUploadResponse complete(UUID courseId, UUID publicId, CompleteUploadRequest req) {
        MediaAsset asset = loadAsset(publicId, courseId);

        // Idempotency guard — allow re-complete only if still UPLOADING
        if (asset.getUploadStatus() == UploadStatus.UPLOADED ||
                asset.getUploadStatus() == UploadStatus.PROCESSING ||
                asset.getUploadStatus() == UploadStatus.READY) {
            throw new BadRequestException("Upload already completed — status: " + asset.getUploadStatus());
        }
        assertStatus(asset, UploadStatus.UPLOADING, "complete");

        List<StorageService.CompletedPart> parts = req.getParts().stream()
                .sorted(Comparator.comparingInt(CompleteUploadRequest.PartEtag::getPartNumber))
                .map(p -> new StorageService.CompletedPart(p.getPartNumber(), p.getEtag()))
                .toList();

        storage.completeMultipartUpload(asset.getS3Key(), asset.getUploadId(), parts);

        asset.setUploadStatus(UploadStatus.UPLOADED);
        mediaAssetRepository.save(asset);

        log.info("Multipart upload complete, queued for transcoding. publicId={}", publicId);

        return CompleteUploadResponse.builder()
                .publicId(asset.getPublicId())
                .status(UploadStatus.UPLOADED.name())
                .build();
    }

    // ── Abort ─────────────────────────────────────────────────────────────────

    @Transactional
    public void abort(UUID courseId, UUID publicId) {
        MediaAsset asset = loadAsset(publicId, courseId);
        assertStatus(asset, UploadStatus.UPLOADING, "abort");

        storage.abortMultipartUpload(asset.getS3Key(), asset.getUploadId());

        asset.setUploadStatus(UploadStatus.FAILED);
        asset.setFailureReason("Aborted by client");
        mediaAssetRepository.save(asset);

        log.info("Multipart upload aborted. publicId={}", publicId);
    }

    // ── Manual retry ──────────────────────────────────────────────────────────

    @Transactional
    public ProcessResponse retryProcessing(UUID courseId, UUID publicId) {
        MediaAsset asset = loadAsset(publicId, courseId);

        if (asset.getUploadStatus() != UploadStatus.FAILED) {
            throw new BadRequestException("Cannot requeue asset in status: " + asset.getUploadStatus());
        }

        // Reset to UPLOADED — TranscodeScheduler picks it up on the next poll
        asset.setUploadStatus(UploadStatus.UPLOADED);
        asset.setFailureReason(null);
        mediaAssetRepository.save(asset);

        log.info("Asset requeued for transcoding. publicId={}", publicId);

        return ProcessResponse.builder()
                .publicId(asset.getPublicId())
                .status(UploadStatus.UPLOADED.name())
                .build();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private MediaAsset loadAsset(UUID publicId, UUID courseId) {
        MediaAsset asset = mediaAssetRepository.findByPublicIdAndIsDeletedFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));
        if (!asset.getCourseId().equals(courseId)) {
            // Return 404 rather than 403 to avoid leaking asset existence across courses
            throw new ResourceNotFoundException("Media asset not found");
        }
        return asset;
    }

    private void assertStatus(MediaAsset asset, UploadStatus expected, String operation) {
        if (asset.getUploadStatus() != expected) {
            throw new BadRequestException(
                    "Cannot " + operation + " — asset status is " + asset.getUploadStatus());
        }
    }
}
