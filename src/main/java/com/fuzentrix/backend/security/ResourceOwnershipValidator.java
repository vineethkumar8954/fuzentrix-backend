package com.fuzentrix.backend.security;

import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ResourceOwnershipValidator {

    private final CourseSectionRepository sectionRepository;
    private final SectionItemRepository itemRepository;
    private final QuizQuestionRepository questionRepository;
    private final MediaAssetRepository mediaAssetRepository;

    /**
     * Validates that sectionId belongs to courseId.
     * Returns the section so callers don't need to fetch it again.
     */
    public CourseSection validateSection(Long sectionId, UUID courseId) {
        return sectionRepository.findByIdAndCourseIdAndIsDeletedFalse(sectionId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Section not found"));
    }

    /**
     * Validates that itemId belongs to a section within courseId.
     * Uses SectionItem → Section → Course traversal via derived query.
     */
    public SectionItem validateItem(Long itemId, UUID courseId) {
        return itemRepository.findByIdAndSectionCourseIdAndIsDeletedFalse(itemId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));
    }

    /**
     * Validates that questionId belongs to a quiz → item → section → courseId chain.
     * First validates the item belongs to the course, then checks the question belongs to
     * the quiz attached to that item.
     */
    public QuizQuestion validateQuestion(Long questionId, Long itemId, UUID courseId) {
        SectionItem item = validateItem(itemId, courseId);
        return questionRepository.findByIdAndQuizItemId(questionId, item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Question not found"));
    }

    /**
     * Validates that mediaId (internal Long) belongs to courseId.
     * Kept for internal callers (e.g. VideoProcessingService).
     */
    public MediaAsset validateMedia(Long mediaId, UUID courseId) {
        return mediaAssetRepository.findByIdAndCourseIdAndIsDeletedFalse(mediaId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));
    }

    /**
     * Validates that a public UUID belongs to courseId.
     * Used by all frontend-facing endpoints after the Long→UUID migration.
     */
    public MediaAsset validateMedia(UUID publicId, UUID courseId) {
        return mediaAssetRepository.findByPublicIdAndCourseIdAndIsDeletedFalse(publicId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));
    }
}
