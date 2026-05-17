package com.fuzentrix.backend.service;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Storage abstraction used by upload services and controllers.
 * Implementations wrap all provider-specific checked exceptions and rethrow as StorageException.
 * Consumers only depend on this interface — swapping providers requires changing only the bean.
 */
public interface StorageService {

    // ── Existing ──────────────────────────────────────────────────────────────

    void uploadBytes(String key, byte[] bytes, String contentType);
    InputStream getObjectStream(String key);
    void uploadStream(String key, InputStream stream, long size, String contentType);
    String getPresignedUrl(String key);

    // ── Multipart upload ──────────────────────────────────────────────────────

    /** Initiates a multipart upload session. Returns the provider-assigned uploadId. */
    MultipartInit initiateMultipartUpload(String key, String contentType);

    /** Returns a presigned PUT URL for a single part. partNumber is 1-based. */
    String presignUploadPart(String key, String uploadId, int partNumber, Duration ttl);

    /** Assembles all uploaded parts into the final object. parts must be sorted ascending by partNumber. */
    void completeMultipartUpload(String key, String uploadId, List<CompletedPart> parts);

    /** Frees all uploaded parts at the provider. Call on client abort or when sweeper finds a stuck UPLOADING asset. */
    void abortMultipartUpload(String key, String uploadId);

    // ── File operations ───────────────────────────────────────────────────────

    /** Downloads an object to a local file path. Streams from provider — no heap buffering. */
    void downloadToFile(String key, Path destination);

    /** Uploads a local file to storage. Content-type is probed from the file extension. */
    void uploadFile(Path file, String key);

    /** Deletes a single object. No-op if the key does not exist. */
    void deleteObject(String key);

    /** Deletes all objects whose key starts with keyPrefix. Used by sweeper to clean up orphaned HLS segments. */
    void deletePrefix(String keyPrefix);

    // ── Inner records ─────────────────────────────────────────────────────────

    /** Returned by initiateMultipartUpload; holds the provider-assigned session token. */
    record MultipartInit(String uploadId) {}

    /**
     * A single assembled part.
     * etag must include surrounding quotes exactly as returned by the provider
     * (e.g. "d41d8cd98f00b204e9800998ecf8427e") — pass through unchanged from the client.
     */
    record CompletedPart(int partNumber, String etag) {}
}
