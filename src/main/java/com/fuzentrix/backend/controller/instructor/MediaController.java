package com.fuzentrix.backend.controller.instructor;

import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.response.MediaAssetResponse;
import com.fuzentrix.backend.dto.response.MediaUploadAcceptedResponse;
import com.fuzentrix.backend.dto.response.QuizImageUploadResponse;
import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.ResourceOwnershipValidator;
import com.fuzentrix.backend.service.MediaUploadService;
import com.fuzentrix.backend.service.StorageService;
import com.fuzentrix.backend.util.FileValidator;
import com.fuzentrix.backend.util.S3KeyGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

@RestController("instructorMediaController")
@RequestMapping("/api/instructor/courses/{courseId}")
@RequiredArgsConstructor
@Tag(name = "Instructor - Media", description = "Media library and quiz image upload")
public class MediaController {

    private final MediaAssetRepository mediaAssetRepository;
    private final MediaUploadService mediaUploadService;
    private final CourseAuthorizationHelper authHelper;
    private final ResourceOwnershipValidator resourceValidator;
    private final FileValidator fileValidator;
    private final S3KeyGenerator s3KeyGenerator;
    private final StorageService storageService;

    @Operation(summary = "Upload a media file",
            description = "Accepts a video, image, or PDF. Returns 202 immediately — upload proceeds " +
                          "asynchronously. Poll GET /media/{mediaId} to check uploadStatus.")
    @ApiResponses({
        @ApiResponse(responseCode = "202", description = "Upload accepted"),
        @ApiResponse(responseCode = "400", description = "File validation failed"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Course not found")
    })
    @PreAuthorize("hasAuthority('MEDIA_UPLOAD')")
    @PostMapping(value = "/media/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResult<MediaUploadAcceptedResponse>> uploadMedia(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @RequestParam("file") MultipartFile file) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        fileValidator.validate(file);

        String s3Key = s3KeyGenerator.generateKey(courseId, file.getContentType(), file.getOriginalFilename());

        MediaAsset asset = MediaAsset.builder()
                .courseId(courseId)
                .uploadedBy(currentUser.getId())
                .originalFilename(file.getOriginalFilename())
                .s3Key(s3Key)
                .uploadStatus(UploadStatus.PROCESSING)
                .build();
        asset = mediaAssetRepository.save(asset);

        Path tempFile;
        try {
            tempFile = Files.createTempFile("media-upload-", "-" + asset.getId());
            file.transferTo(tempFile);
        } catch (IOException e) {
            throw new BadRequestException("Unable to read uploaded file");
        }

        mediaUploadService.processUpload(asset.getId(), tempFile, s3Key,
                file.getContentType(), file.getSize());

        MediaUploadAcceptedResponse data = MediaUploadAcceptedResponse.builder()
                .mediaId(asset.getId())
                .originalFilename(asset.getOriginalFilename())
                .s3Key(s3Key)
                .uploadStatus("PROCESSING")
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
    @PreAuthorize("hasAuthority('MEDIA_UPLOAD')")
    @GetMapping("/media")
    public ResponseEntity<ApiResult<List<MediaAssetResponse>>> listMedia(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        List<MediaAsset> assets = mediaAssetRepository.findByCourseIdAndIsDeletedFalseOrderByCreatedAtDesc(courseId);
        List<MediaAssetResponse> data = assets.stream().map(this::mapToResponse).toList();
        return ResponseEntity.ok(ApiResult.ok(data));
    }

    @Operation(summary = "Get a media asset", description = "Returns a single media asset by ID. Use this to poll uploadStatus.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Media asset returned"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Media asset not found")
    })
    @PreAuthorize("hasAuthority('MEDIA_UPLOAD')")
    @GetMapping("/media/{mediaId}")
    public ResponseEntity<ApiResult<MediaAssetResponse>> getMedia(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long mediaId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        MediaAsset asset = resourceValidator.validateMedia(mediaId, courseId);
        return ResponseEntity.ok(ApiResult.ok(mapToResponse(asset)));
    }

    @Operation(summary = "Delete a media asset", description = "Soft-deletes a media asset. Cannot be undone.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Media asset deleted"),
        @ApiResponse(responseCode = "403", description = "Insufficient permissions"),
        @ApiResponse(responseCode = "404", description = "Media asset not found")
    })
    @PreAuthorize("hasAuthority('MEDIA_UPLOAD')")
    @DeleteMapping("/media/{mediaId}")
    public ResponseEntity<ApiResult<Void>> deleteMedia(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable UUID courseId,
            @PathVariable Long mediaId) {
        authHelper.loadAndAuthorize(courseId, currentUser.getId());
        MediaAsset asset = resourceValidator.validateMedia(mediaId, courseId);
        asset.setIsDeleted(true);
        asset.setDeletedAt(java.time.OffsetDateTime.now());
        asset.setDeletedBy(currentUser.getId());
        mediaAssetRepository.save(asset);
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
    @PreAuthorize("hasAuthority('MEDIA_UPLOAD')")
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

    private MediaAssetResponse mapToResponse(MediaAsset asset) {
        return MediaAssetResponse.builder()
                .mediaId(asset.getId())
                .originalFilename(asset.getOriginalFilename())
                .s3Key(asset.getS3Key())
                .mimeType(asset.getMimeType())
                .fileSizeBytes(asset.getFileSizeBytes())
                .durationSeconds(asset.getDurationSeconds())
                .uploadStatus(asset.getUploadStatus().name())
                .build();
    }
}
