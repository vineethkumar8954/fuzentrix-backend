package com.fuzentrix.backend.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class CompleteUploadRequest {

    @NotEmpty
    @Valid
    private List<PartEtag> parts;

    @Getter
    @Setter
    public static class PartEtag {
        @Min(1)
        private int partNumber;

        @NotBlank
        private String etag;
    }
}
