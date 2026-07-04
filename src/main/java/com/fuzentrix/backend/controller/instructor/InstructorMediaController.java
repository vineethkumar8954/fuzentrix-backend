package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.CompleteUploadRequest;
import com.fuzentrix.backend.dto.request.InitiateUploadRequest;
import com.fuzentrix.backend.dto.response.CompleteUploadResponse;
import com.fuzentrix.backend.dto.response.InitiateUploadResponse;
import com.fuzentrix.backend.dto.response.ProcessResponse;
import com.fuzentrix.backend.dto.response.SignPartResponse;
import com.fuzentrix.backend.dto.response.MediaAssetResponse;
import com.fuzentrix.backend.dto.response.MediaUploadAcceptedResponse;
import com.fuzentrix.backend.dto.response.QuizImageUploadResponse;
import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.repository.VideoContentRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.ResourceOwnershipValidator;
import com.fuzentrix.backend.service.MediaUploadService;
import com.fuzentrix.backend.service.StorageService;
import com.fuzentrix.backend.service.media.MultipartUploadService;
import com.fuzentrix.backend.service.media.StreamTokenService;
import com.fuzentrix.backend.dto.response.StreamUrlResponse;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.util.FileValidator;
import com.fuzentrix.backend.util.S3KeyGenerator;
import com.fuzentrix.backend.exception.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@RestController("instructorMediaController")
@RequestMapping("/api/v1/instructor/courses/{courseId}")
@RequiredArgsConstructor
@Tag(name = "Instructor - Media", description = "Media library and quiz image upload")
public class InstructorMediaController {

    private final MediaAssetRepository mediaAssetRepository;
    private final VideoContentRepository videoContentRepository;
    private final MediaUploadService mediaUploadService;
    private final MultipartUploadService multipartUploadService;
    private final StreamTokenService streamTokenService;
    private final CourseAuthorizationHelper authHelper;
    private final ResourceOwnershipValidator resourceValidator;
    private final FileValidator fileValidator;
    private final S3KeyGenerator s3KeyGenerator;
    private final StorageService storageService;

    @Value("${cdn.base-url}")
    private String cdnBaseUrl;

    @Operation(summary = "Upload a media file",
            description = "Accepts a video, image, or PDF. Returns 202 immediately — upload proceeds " +
                          "asynchronously. Poll GET /media/{publicId} to check uploadStatus.")
    @ApiResponses({
        @ApiResponse(responseCode = "202", description = "Upload accepted"),
        @ApiResponse(responseCode = "400", description = "File validation failed"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping(value = "/media/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResult<MediaUploadAcceptedResponse>> uploadMedia(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @RequestParam("file") MultipartFile file) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        fileValidator.validate(file);

        MediaAsset asset = mediaUploadService.acceptUpload(courseId, currentUser.getId(), file);

        MediaUploadAcceptedResponse data = MediaUploadAcceptedResponse.builder()
                .publicId(asset.getPublicId())
                .originalFilename(asset.getOriginalFilename())
                .s3Key(asset.getS3Key())
                .uploadStatus(asset.getUploadStatus().name())
                .build();

        return ResponseEntity.status(202).body(ApiResult.<MediaUploadAcceptedResponse>builder()
                .success(true).statusCode(202).message("Upload accepted, processing").data(data).build());
    }

    @Operation(summary = "List media assets", description = "Returns all non-deleted media assets for the course.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Media list returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/media")
    public ResponseEntity<ApiResult<List<MediaAssetResponse>>> listMedia(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        List<MediaAsset> assets = mediaAssetRepository.findByCourseIdAndIsDeletedFalseOrderByCreatedAtDesc(courseId);
        List<MediaAssetResponse> data = assets.stream().map(this::mapToResponse).toList();
        return ResponseEntity.ok(ApiResult.ok(data));
    }

    @Operation(summary = "Get a media asset",
            description = "Returns a single media asset by public UUID. Use this to poll uploadStatus.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Media asset returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Media asset not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/media/{publicId}")
    public ResponseEntity<ApiResult<MediaAssetResponse>> getMedia(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable UUID publicId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        MediaAsset asset = resourceValidator.validateMedia(publicId, courseId);
        return ResponseEntity.ok(ApiResult.ok(mapToResponse(asset)));
    }

    @Operation(summary = "Delete a media asset", description = "Soft-deletes a media asset. Blocked if the asset is linked to an active course item.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Media asset deleted"),
        @ApiResponse(responseCode = "400", description = "Asset is linked to an active item"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Media asset not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @DeleteMapping("/media/{publicId}")
    public ResponseEntity<ApiResult<Void>> deleteMedia(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable UUID publicId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        MediaAsset asset = resourceValidator.validateMedia(publicId, courseId);
        if (videoContentRepository.existsByMediaAssetIdAndItemIsDeletedFalse(asset.getId())) {
            throw new BadRequestException("Cannot delete a media asset that is linked to an active course item");
        }
        asset.setIsDeleted(true);
        asset.setDeletedAt(OffsetDateTime.now());
        asset.setDeletedBy(currentUser.getId());
        mediaAssetRepository.save(asset);
        log.info("Soft-deleted media asset publicId={} courseId={}", publicId, courseId);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Media asset deleted").data(null).build());
    }

    @Operation(summary = "Upload a quiz image",
            description = "Synchronous upload for small quiz/option images (JPEG, PNG, WebP only). " +
                          "Returns 201 with the s3Key to use in question/option requests. " +
                          "Quiz images are NOT tracked in the media library.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Image uploaded"),
        @ApiResponse(responseCode = "400", description = "File validation failed or not an image"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping(value = "/quiz-images/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResult<QuizImageUploadResponse>> uploadQuizImage(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @RequestParam("file") MultipartFile file) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        fileValidator.validateQuizImage(file);

        String s3Key = s3KeyGenerator.generateQuizImageKey(courseId, file.getOriginalFilename());
        try {
            storageService.uploadBytes(s3Key, file.getBytes(), file.getContentType());
        } catch (IOException e) {
            throw new BadRequestException("Unable to read uploaded file");
        }

        return ResponseEntity.status(201).body(ApiResult.created(
                QuizImageUploadResponse.builder().s3Key(s3Key).build()));
    }

    // ── Video multipart endpoints ─────────────────────────────────────────────────

    @Operation(summary = "Initiate multipart video upload")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping("/media/video/initiate")
    public ResponseEntity<ApiResult<InitiateUploadResponse>> initiateVideoUpload(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @RequestBody @Valid ApiRequest<InitiateUploadRequest> request) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        InitiateUploadResponse data = multipartUploadService.initiate(
                courseId, currentUser.getId(), request.getInputData());
        return ResponseEntity.status(201).body(
            ApiResult.<InitiateUploadResponse>builder()
                .success(true).statusCode(201).message("Multipart upload initiated")
                .requestToken(request.getRequestToken()).data(data).build());
    }

    @Operation(summary = "Get presigned URL for one upload part")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/media/{publicId}/multipart/sign-part")
    public ResponseEntity<ApiResult<SignPartResponse>> signPart(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable UUID publicId,
            @RequestParam int partNumber) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        SignPartResponse data = multipartUploadService.signPart(courseId, publicId, partNumber);
        return ResponseEntity.ok(ApiResult.<SignPartResponse>builder()
                .success(true).statusCode(200).message("Part signed").data(data).build());
    }

    @Operation(summary = "Complete multipart upload — assembles file and queues for transcoding")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping("/media/{publicId}/multipart/complete")
    public ResponseEntity<ApiResult<CompleteUploadResponse>> completeUpload(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable UUID publicId,
            @RequestBody @Valid ApiRequest<CompleteUploadRequest> request) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        CompleteUploadResponse data = multipartUploadService.complete(
                courseId, publicId, request.getInputData());
        return ResponseEntity.status(202).body(
            ApiResult.<CompleteUploadResponse>builder()
                .success(true).statusCode(202).message("Upload complete, queued for transcoding")
                .requestToken(request.getRequestToken()).data(data).build());
    }

    @Operation(summary = "Abort multipart upload")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @DeleteMapping("/media/{publicId}/multipart")
    public ResponseEntity<ApiResult<Void>> abortUpload(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable UUID publicId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        multipartUploadService.abort(courseId, publicId);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("Multipart upload aborted").data(null).build());
    }

    @Operation(summary = "Manually retry transcoding for a FAILED asset")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @PostMapping("/media/{publicId}/process")
    public ResponseEntity<ApiResult<ProcessResponse>> retryProcessing(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable UUID publicId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        ProcessResponse data = multipartUploadService.retryProcessing(courseId, publicId);
        return ResponseEntity.status(202).body(ApiResult.<ProcessResponse>builder()
                .success(true).statusCode(202).message("Requeued for transcoding").data(data).build());
    }

    // ── Stream URL ────────────────────────────────────────────────────────────────

    @Operation(summary = "Get instructor stream URL for a READY video")
    @PreAuthorize("hasAuthority('COURSE_MANAGE')")
    @GetMapping("/media/{publicId}/stream-url")
    public ResponseEntity<ApiResult<StreamUrlResponse>> getStreamUrl(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable UUID publicId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());

        MediaAsset asset = mediaAssetRepository
                .findByPublicIdAndCourseIdAndIsDeletedFalse(publicId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));

        if (asset.getUploadStatus() != UploadStatus.READY) {
            return ResponseEntity.status(409).body(ApiResult.<StreamUrlResponse>builder()
                    .success(false).statusCode(409)
                    .message("Cannot get stream URL — asset status is " + asset.getUploadStatus())
                    .data(null).build());
        }

        StreamTokenService.StreamToken streamToken = streamTokenService.generate(asset.getPublicId());
        // Manifest key derived at runtime — never stored in DB
        String manifestKey = s3KeyGenerator.generateHlsPrefix(asset.getCourseId(), asset.getPublicId()) + "master.m3u8";
        String manifestUrl = buildManifestUrl(manifestKey, asset.getPublicId(), streamToken.expiry());

        StreamUrlResponse data = StreamUrlResponse.builder()
                .manifestUrl(manifestUrl)
                .token(streamToken.token())
                .expiry(streamToken.expiry())
                .refreshUrl("/api/v1/instructor/courses/" + courseId + "/media/" + publicId + "/stream-url")
                .build();

        return ResponseEntity.ok(ApiResult.ok(data));
    }

    private String buildManifestUrl(String manifestKey, UUID assetId, long expiry) {
        String base = cdnBaseUrl.endsWith("/") ? cdnBaseUrl.substring(0, cdnBaseUrl.length() - 1) : cdnBaseUrl;
        if (base.endsWith("/api/v1/media/hls")) {
            return base + "?key=" + encode(manifestKey) + "&assetId=" + assetId + "&exp=" + expiry;
        }
        return base + "/" + manifestKey + "?assetId=" + assetId + "&exp=" + expiry;
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    // -------------------------------------------------------------------------
    // Mapper
    // -------------------------------------------------------------------------

    private MediaAssetResponse mapToResponse(MediaAsset asset) {
        boolean isVideo = asset.getMimeType() != null && asset.getMimeType().startsWith("video/");
        return MediaAssetResponse.builder()
                .publicId(asset.getPublicId())
                .originalFilename(asset.getOriginalFilename())
                .mimeType(asset.getMimeType())
                .fileSizeBytes(asset.getFileSizeBytes())
                .durationSeconds(asset.getDurationSeconds())
                .uploadStatus(asset.getUploadStatus().name())
                // Only expose failureReason when FAILED — it may contain internal details otherwise
                .failureReason(asset.getUploadStatus().name().equals("FAILED") ? asset.getFailureReason() : null)
                .createdAt(asset.getCreatedAt())
                // Videos use the /stream-url endpoint (HLS); images and PDFs stream via /api/v1/media/stream-url
                .s3Key(isVideo ? null : asset.getS3Key())
                .build();
    }
}
