package com.fuzentrix.backend.service;

import com.fuzentrix.backend.exception.StorageException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.UploadPartPresignRequest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class S3StorageService implements StorageService {

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;

    @Value("${cloudflare.r2.bucket-name}")
    private String bucketName;

    @PostConstruct
    public void initBucket() {
        try {
            s3Client.headBucket(b -> b.bucket(bucketName));
            log.info("Verified storage bucket: {}", bucketName);
        } catch (NoSuchBucketException e) {
            s3Client.createBucket(b -> b.bucket(bucketName));
            log.info("Created storage bucket: {}", bucketName);
        } catch (Exception e) {
            log.warn("Could not verify bucket {}: {}", bucketName, e.getMessage());
        }
    }

    // ── Existing ──────────────────────────────────────────────────────────────

    @Override
    public void uploadBytes(String key, byte[] bytes, String contentType) {
        try {
            s3Client.putObject(
                    PutObjectRequest.builder().bucket(bucketName).key(key).contentType(contentType).build(),
                    RequestBody.fromBytes(bytes)
            );
        } catch (Exception e) {
            log.error("S3 uploadBytes failed for key {}: {}", key, e.getMessage());
            throw new StorageException("Failed to upload file", e);
        }
    }

    @Override
    public void uploadStream(String key, InputStream stream, long size, String contentType) {
        try {
            s3Client.putObject(
                    PutObjectRequest.builder().bucket(bucketName).key(key)
                            .contentType(contentType).contentLength(size).build(),
                    RequestBody.fromInputStream(stream, size)
            );
        } catch (Exception e) {
            log.error("S3 uploadStream failed for key {}: {}", key, e.getMessage());
            throw new StorageException("Failed to upload stream", e);
        }
    }

    @Override
    public String getPresignedUrl(String key) {
        try {
            GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofMinutes(30))
                    .getObjectRequest(r -> r.bucket(bucketName).key(key))
                    .build();
            return s3Presigner.presignGetObject(presignRequest).url().toString();
        } catch (Exception e) {
            log.error("S3 presign failed for key {}: {}", key, e.getMessage());
            throw new StorageException("Failed to generate presigned URL", e);
        }
    }

    @Override
    public InputStream getObjectStream(String key) {
        try {
            return s3Client.getObject(
                    GetObjectRequest.builder().bucket(bucketName).key(key).build(),
                    ResponseTransformer.toInputStream()
            );
        } catch (Exception e) {
            log.error("getObjectStream failed for key {}: {}", key, e.getMessage());
            throw new StorageException("Failed to stream file from storage", e);
        }
    }

    // ── Multipart upload ──────────────────────────────────────────────────────

    @Override
    public MultipartInit initiateMultipartUpload(String key, String contentType) {
        try {
            CreateMultipartUploadResponse response = s3Client.createMultipartUpload(
                    CreateMultipartUploadRequest.builder()
                            .bucket(bucketName).key(key).contentType(contentType).build()
            );
            log.info("Initiated multipart upload key={} uploadId={}", key, response.uploadId());
            return new MultipartInit(response.uploadId());
        } catch (Exception e) {
            log.error("initiateMultipartUpload failed for key={}: {}", key, e.getMessage());
            throw new StorageException("Failed to initiate multipart upload", e);
        }
    }

    @Override
    public String presignUploadPart(String key, String uploadId, int partNumber, Duration ttl) {
        try {
            UploadPartPresignRequest presignRequest = UploadPartPresignRequest.builder()
                    .signatureDuration(ttl)
                    .uploadPartRequest(r -> r.bucket(bucketName).key(key)
                            .uploadId(uploadId).partNumber(partNumber))
                    .build();
            String url = s3Presigner.presignUploadPart(presignRequest).url().toString();
            log.debug("Presigned part URL for key={} part={}", key, partNumber);
            return url;
        } catch (Exception e) {
            log.error("presignUploadPart failed for key={} part={}: {}", key, partNumber, e.getMessage());
            throw new StorageException("Failed to presign upload part", e);
        }
    }

    @Override
    public void completeMultipartUpload(String key, String uploadId, List<CompletedPart> parts) {
        try {
            List<software.amazon.awssdk.services.s3.model.CompletedPart> awsParts = parts.stream()
                    .map(p -> software.amazon.awssdk.services.s3.model.CompletedPart.builder()
                            .partNumber(p.partNumber()).eTag(p.etag()).build())
                    .toList();

            s3Client.completeMultipartUpload(CompleteMultipartUploadRequest.builder()
                    .bucket(bucketName).key(key).uploadId(uploadId)
                    .multipartUpload(m -> m.parts(awsParts))
                    .build());
            log.info("Completed multipart upload key={} parts={}", key, parts.size());
        } catch (Exception e) {
            log.error("completeMultipartUpload failed for key={}: {}", key, e.getMessage());
            throw new StorageException("Failed to complete multipart upload", e);
        }
    }

    @Override
    public void abortMultipartUpload(String key, String uploadId) {
        try {
            s3Client.abortMultipartUpload(AbortMultipartUploadRequest.builder()
                    .bucket(bucketName).key(key).uploadId(uploadId).build());
            log.info("Aborted multipart upload key={} uploadId={}", key, uploadId);
        } catch (Exception e) {
            log.error("abortMultipartUpload failed for key={}: {}", key, e.getMessage());
            throw new StorageException("Failed to abort multipart upload", e);
        }
    }

    // ── File operations ───────────────────────────────────────────────────────

    @Override
    public void downloadToFile(String key, Path destination) {
        try {
            log.info("Downloading key={} to {}", key, destination);
            s3Client.getObject(
                    GetObjectRequest.builder().bucket(bucketName).key(key).build(),
                    ResponseTransformer.toFile(destination)
            );
            log.info("Download complete key={} size={} bytes", key, Files.size(destination));
        } catch (Exception e) {
            log.error("downloadToFile failed for key={}: {}", key, e.getMessage());
            throw new StorageException("Failed to download file from storage", e);
        }
    }

    @Override
    public void uploadFile(Path file, String key) {
        try {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucketName).key(key)
                            .contentType(contentTypeForKey(key))
                            .build(),
                    RequestBody.fromFile(file)
            );
            log.debug("Uploaded file {} to key={}", file.getFileName(), key);
        } catch (SdkException e) {
            log.error("uploadFile failed for key={}: {}", key, e.getMessage());
            throw new StorageException("Failed to upload file: " + file.getFileName(), e);
        }
    }

    private String contentTypeForKey(String key) {
        String lower = key.toLowerCase();
        if (lower.endsWith(".m3u8")) {
            return "application/vnd.apple.mpegurl";
        }
        if (lower.endsWith(".ts")) {
            return "video/mp2t";
        }
        if (lower.endsWith(".mp4")) {
            return "video/mp4";
        }
        if (lower.endsWith(".webm")) {
            return "video/webm";
        }
        if (lower.endsWith(".mov")) {
            return "video/quicktime";
        }
        try {
            String contentType = Files.probeContentType(Path.of(key));
            return contentType != null ? contentType : "application/octet-stream";
        } catch (IOException ignored) {
            return "application/octet-stream";
        }
    }

    @Override
    public void deleteObject(String key) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucketName).key(key).build());
            log.debug("Deleted object key={}", key);
        } catch (Exception e) {
            log.error("deleteObject failed for key={}: {}", key, e.getMessage());
            throw new StorageException("Failed to delete object", e);
        }
    }

    @Override
    public void deletePrefix(String keyPrefix) {
        try {
            ListObjectsV2Iterable pages = s3Client.listObjectsV2Paginator(
                    ListObjectsV2Request.builder().bucket(bucketName).prefix(keyPrefix).build()
            );
            // Paginator pages are ≤1000 objects — one batch delete call per page
            pages.forEach(page -> {
                List<ObjectIdentifier> keys = page.contents().stream()
                        .map(obj -> ObjectIdentifier.builder().key(obj.key()).build())
                        .toList();
                if (!keys.isEmpty()) {
                    s3Client.deleteObjects(r -> r.bucket(bucketName)
                            .delete(d -> d.objects(keys)));
                }
            });
            log.info("Deleted all objects under prefix={}", keyPrefix);
        } catch (Exception e) {
            log.error("deletePrefix failed for prefix={}: {}", keyPrefix, e.getMessage());
            throw new StorageException("Failed to delete objects with prefix: " + keyPrefix, e);
        }
    }
}
