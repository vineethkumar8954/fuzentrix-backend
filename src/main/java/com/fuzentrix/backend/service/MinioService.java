package com.fuzentrix.backend.service;

import com.fuzentrix.backend.exception.StorageException;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.MinioException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class MinioService implements StorageService {

    private final MinioClient minioClient;

    @Value("${minio.bucketName}")
    private String bucketName;

    /**
     * Upload an object to a specific folder path within the single configured bucket.
     * Use this to separate files by course.
     * Example folder paths: "courses/course-101", "courses/course-101/thumbnails"
     */
    public String uploadFile(String folderPath, String filename, MultipartFile file)
            throws MinioException, IOException, InvalidKeyException, NoSuchAlgorithmException {
        ensureBucketExists();

        // Sanitize folder path (remove trailing slash if any)
        String sanitizedPath = folderPath.endsWith("/")
                ? folderPath.substring(0, folderPath.length() - 1)
                : folderPath;

        // Format object name to achieve separation
        String objectName = String.format("%s/%s", sanitizedPath, filename);

        try (InputStream inputStream = file.getInputStream()) {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(objectName)
                            .stream(inputStream, file.getSize(), -1)
                            .contentType(file.getContentType())
                            .build()
            );
        }
        log.info("File uploaded successfully to: {}/{}", bucketName, objectName);
        return objectName;
    }

    @Override
    public void uploadBytes(String s3Key, byte[] bytes, String contentType) {
        try {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucketName)
                            .object(s3Key)
                            .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                            .contentType(contentType)
                            .headers(Map.of("Content-Disposition", "attachment"))
                            .build()
            );
        } catch (MinioException | IOException | InvalidKeyException | NoSuchAlgorithmException e) {
            throw new StorageException("Failed to upload object: " + s3Key, e);
        }
    }

    private void ensureBucketExists()
            throws MinioException, IOException, InvalidKeyException, NoSuchAlgorithmException {
        boolean found = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
        if (!found) {
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
            log.info("Created MinIO bucket: {}", bucketName);
        }
    }
}
