package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.ResourceType;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@SuperBuilder
public class ResourceItemDetailResponse extends ItemDetailResponse {
    private ResourceType resourceType;
    private String accessUrl;
    private String externalUrl;
}
