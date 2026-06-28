package com.fuzentrix.backend.exception;

import com.fuzentrix.backend.dto.common.ApiResult;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GlobalExceptionHandlerTest {

    @Test
    void storageExceptionsReturnServiceUnavailable() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        ResponseEntity<ApiResult<Void>> response = handler.handleStorageUnavailable(
                new StorageException("Failed to initiate multipart upload", new RuntimeException("boom")));

        assertEquals(503, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertFalse(response.getBody().isSuccess());
        assertEquals(503, response.getBody().getStatusCode());
        assertEquals("Upload storage is temporarily unavailable", response.getBody().getMessage());
    }
}
