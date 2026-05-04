package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.ItemType;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@SuperBuilder
public abstract class ItemDetailResponse {
    private Long itemId;
    private String title;
    private ItemType itemType;
    private boolean isCompleted;
}
