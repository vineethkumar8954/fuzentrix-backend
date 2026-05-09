package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
public class StudentStreamUrlResponse {
    private String manifestUrl;
    private String token;
    private long expiry;
    private String refreshUrl;
}
