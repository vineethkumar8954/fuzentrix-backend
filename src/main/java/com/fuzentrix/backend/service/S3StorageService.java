package com.fuzentrix.backend.service;

import com.fuzentrix.backend.exception.StorageException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.InputStream;
import java.time.Duration;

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
                    PutObjectRequest.builder().bucket(bucketName).key(key).contentType(contentType).contentLength(size).build(),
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
}
