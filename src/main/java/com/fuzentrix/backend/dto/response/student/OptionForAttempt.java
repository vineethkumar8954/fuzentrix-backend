package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
public class OptionForAttempt {
    private Long optionId;
    private String optionText;
    private String attachedImageUrl;
}
