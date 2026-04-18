package com.fuzentrix.backend.service;

/**
 * Storage abstraction used by upload services and controllers.
 * Implementations (MinioService, S3Service, etc.) wrap all provider-specific
 * checked exceptions internally and rethrow as StorageException.
 * Consumers only depend on this interface — swapping providers requires
 * changing only the implementation bean, not the callers.
 */
public interface StorageService {
    void uploadBytes(String key, byte[] bytes, String contentType);
    void uploadStream(String key, java.io.InputStream stream, long size, String contentType);
    String getPresignedUrl(String key);
}
