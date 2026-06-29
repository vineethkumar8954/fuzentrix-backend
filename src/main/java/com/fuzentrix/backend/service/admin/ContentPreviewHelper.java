package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.entity.ResourceContent;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.VideoContent;
import com.fuzentrix.backend.enums.ResourceType;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.repository.ResourceContentRepository;
import com.fuzentrix.backend.repository.VideoContentRepository;
import com.fuzentrix.backend.service.StorageService;
import com.fuzentrix.backend.service.media.StreamTokenService;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;

/**
 * Shared content delivery logic for both admin preview and student explore preview.
 * Generates stream tokens and presigned URLs without requiring an active enrollment.
 */
@Service
@RequiredArgsConstructor
public class ContentPreviewHelper {

    private final VideoContentRepository videoContentRepository;
    private final ResourceContentRepository resourceContentRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final StorageService storageService;
    private final StreamTokenService streamTokenService;
    private final S3KeyGenerator s3KeyGenerator;

    @Value("${cdn.base-url}")
    private String cdnBaseUrl;

    @Transactional(readOnly = true)
    public VideoPreviewResult buildVideoPreview(SectionItem item) {
        VideoContent videoContent = videoContentRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Video content not found"));

        java.util.UUID mediaAssetPublicId = null;
        String manifestUrl = null;
        String token = null;
        Long expiry = null;

        if (videoContent.getMediaAssetId() != null) {
            MediaAsset mediaAsset = mediaAssetRepository.findByIdAndIsDeletedFalse(videoContent.getMediaAssetId())
                    .orElse(null);
            if (mediaAsset != null) {
                mediaAssetPublicId = mediaAsset.getPublicId();
                if (mediaAsset.getUploadStatus() == UploadStatus.READY) {
                    StreamTokenService.StreamToken streamToken = streamTokenService.generate(mediaAsset.getPublicId());
                    manifestUrl = buildManifestUrl(manifestKeyFor(mediaAsset), mediaAsset.getPublicId().toString(), streamToken.expiry());
                    token = streamToken.token();
                    expiry = streamToken.expiry();
                }
            }
        }

        return new VideoPreviewResult(videoContent.getDurationSeconds(), mediaAssetPublicId, manifestUrl, token, expiry);
    }

    @Transactional(readOnly = true)
    public ResourcePreviewResult buildResourcePreview(SectionItem item) {
        ResourceContent resourceContent = resourceContentRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Resource content not found"));

        if (resourceContent.getResourceType() == ResourceType.LINK) {
            return new ResourcePreviewResult(resourceContent.getResourceType(), resourceContent.getFileUrl(), null);
        }

        String presignedUrl = storageService.getPresignedUrl(resourceContent.getFileUrl());
        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(15);
        return new ResourcePreviewResult(resourceContent.getResourceType(), presignedUrl, expiresAt);
    }

    private String buildManifestUrl(String manifestKey, String assetId, long expiry) {
        String base = cdnBaseUrl.endsWith("/") ? cdnBaseUrl.substring(0, cdnBaseUrl.length() - 1) : cdnBaseUrl;
        if (base.endsWith("/api/v1/media/hls")) {
            return base + "?key=" + encode(manifestKey) + "&assetId=" + assetId + "&exp=" + expiry;
        }
        return base + "/" + manifestKey + "?assetId=" + assetId + "&exp=" + expiry;
    }

    private String manifestKeyFor(MediaAsset mediaAsset) {
        if (mediaAsset.getManifestKey() != null && !mediaAsset.getManifestKey().isBlank()) {
            return mediaAsset.getManifestKey();
        }
        return s3KeyGenerator.generateHlsPrefix(mediaAsset.getCourseId(), mediaAsset.getPublicId()) + "master.m3u8";
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public record VideoPreviewResult(Long durationSeconds, java.util.UUID mediaAssetPublicId, String manifestUrl, String token, Long expiry) {}
    public record ResourcePreviewResult(ResourceType resourceType, String resourceUrl, OffsetDateTime expiresAt) {}
}
