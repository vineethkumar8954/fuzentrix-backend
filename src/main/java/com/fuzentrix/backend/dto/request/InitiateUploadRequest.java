package com.fuzentrix.backend.dto.request;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InitiateUploadRequest {

    @NotBlank
    private String filename;

    @NotBlank
    @Pattern(regexp = "video/.+", message = "mimeType must be a video type (e.g. video/mp4)")
    private String mimeType;

    @NotNull
    @Positive
    private Long fileSizeBytes;

    @Min(value = 5_242_880, message = "partSizeBytes must be at least 5 MiB (5242880 bytes)")
    private Long partSizeBytes;  // optional — defaults to 16 MiB server-side if null
}
