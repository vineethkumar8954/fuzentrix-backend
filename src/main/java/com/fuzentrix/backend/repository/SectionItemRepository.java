package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.enums.ContentReleaseTrack;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SectionItemRepository extends JpaRepository<SectionItem, Long> {

    // IDOR prevention — traverses section.course.id via JPA property navigation
    Optional<SectionItem> findByIdAndSectionCourseIdAndIsDeletedFalse(Long id, UUID courseId);

    List<SectionItem> findBySectionIdAndIsDeletedFalseOrderBySortOrderAsc(Long sectionId);

    @Query("SELECT COALESCE(MAX(si.sortOrder), 0) FROM SectionItem si WHERE si.section.id = :sectionId AND si.isDeleted = false")
    int findMaxSortOrderBySectionId(@Param("sectionId") Long sectionId);

    @Query("SELECT COUNT(si) > 0 FROM SectionItem si WHERE si.section.course.id = :courseId AND si.isDeleted = false AND si.status = :status")
    boolean existsByCourseIdAndStatus(@Param("courseId") UUID courseId, @Param("status") PublishStatus status);

    // Bulk update — used by APPROVE transition to mark all items as PUBLISHED
    @Modifying
    @Query("UPDATE SectionItem si SET si.status = :status WHERE si.section.course.id = :courseId AND si.isDeleted = false")
    void updateStatusByCourseId(@Param("courseId") UUID courseId, @Param("status") PublishStatus status);

    @Query("SELECT COUNT(si) FROM SectionItem si WHERE si.section.id = :sectionId AND si.isDeleted = false")
    long countNonDeletedBySectionId(@Param("sectionId") Long sectionId);

    @Query("SELECT COUNT(si) FROM SectionItem si WHERE si.section.id = :sectionId AND si.isDeleted = false AND si.status = :status")
    long countNonDeletedBySectionIdAndStatus(@Param("sectionId") Long sectionId, @Param("status") PublishStatus status);

    @Modifying
    @Query("UPDATE SectionItem si SET si.isDeleted = true, si.sortOrder = null, si.deletedAt = :now, si.deletedBy = :userId " +
           "WHERE si.section.id = :sectionId AND si.isDeleted = false")
    void softDeleteBySectionId(@Param("sectionId") Long sectionId,
                                @Param("now") OffsetDateTime now,
                                @Param("userId") UUID userId);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND si.status = :published
          AND cs.isDeleted = false
          AND cs.status IN (:published, com.fuzentrix.backend.enums.PublishStatus.PENDING_DELETE)
        ORDER BY cs.sortOrder ASC, si.sortOrder ASC
        """)
    List<SectionItem> findPublishedItemsForCourse(
            @Param("courseId") UUID courseId,
            @Param("published") PublishStatus published);

    @Query("""
        SELECT COUNT(si) FROM SectionItem si
        JOIN si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND cs.isDeleted = false
          AND si.itemType <> :codingTask
          AND (
            (cs.status IN (:published, com.fuzentrix.backend.enums.PublishStatus.PENDING_DELETE) AND si.status = :published)
            OR si.contentReleaseTrack IN :announcedTracks
          )
        """)
    int countTotalCompletableItems(
            @Param("courseId") UUID courseId,
            @Param("published") PublishStatus published,
            @Param("codingTask") ItemType codingTask,
            @Param("announcedTracks") Collection<ContentReleaseTrack> announcedTracks);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN FETCH si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND cs.isDeleted = false
          AND (
            (cs.status IN (:publishedStatus, com.fuzentrix.backend.enums.PublishStatus.PENDING_DELETE)
             AND si.status = :publishedStatus)
            OR si.contentReleaseTrack IN :announcedTracks
          )
        ORDER BY cs.sortOrder ASC, si.sortOrder ASC
        """)
    List<SectionItem> findVisibleItemsForCourse(
            @Param("courseId") UUID courseId,
            @Param("publishedStatus") PublishStatus publishedStatus,
            @Param("announcedTracks") Collection<ContentReleaseTrack> announcedTracks);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND si.status = :published
          AND cs.isDeleted = false
          AND cs.status IN (:published, com.fuzentrix.backend.enums.PublishStatus.PENDING_DELETE)
          AND (si.availableAt IS NULL OR si.availableAt <= :now)
        ORDER BY cs.sortOrder ASC, si.sortOrder ASC
        """)
    List<SectionItem> findAvailablePublishedItemsForCourse(
            @Param("courseId") UUID courseId,
            @Param("published") PublishStatus published,
            @Param("now") OffsetDateTime now);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN si.section cs
        WHERE si.id = :itemId
          AND cs.course.id = :courseId
          AND si.isDeleted = false
          AND si.status = :published
          AND cs.isDeleted = false
          AND cs.status IN (:published, com.fuzentrix.backend.enums.PublishStatus.PENDING_DELETE)
          AND (si.availableAt IS NULL OR si.availableAt <= :now)
        """)
    Optional<SectionItem> findExploreVisiblePublishedItem(
            @Param("courseId") UUID courseId,
            @Param("itemId") Long itemId,
            @Param("published") PublishStatus published,
            @Param("now") OffsetDateTime now);

    @Query("""
        SELECT COUNT(si) FROM SectionItem si
        JOIN si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND si.status = :published
          AND cs.isDeleted = false
          AND si.itemType <> :codingTask
        """)
    long countCompletablePublishedItemsByCourseId(
            @Param("courseId") UUID courseId,
            @Param("published") PublishStatus published,
            @Param("codingTask") ItemType codingTask);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN FETCH si.section cs
        JOIN FETCH cs.course c
        WHERE cs.course.author.id = :authorId
          AND si.isDeleted = false
          AND cs.isDeleted = false
        ORDER BY cs.course.id, si.id
        """)
    List<SectionItem> findAllByAuthorIdAndNotDeleted(@Param("authorId") UUID authorId);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN FETCH si.section cs
        JOIN FETCH cs.course c
        JOIN FETCH c.author a
        LEFT JOIN FETCH a.userProfile
        WHERE si.status = :status AND si.isDeleted = false
        ORDER BY si.updatedAt ASC
        """)
    Page<SectionItem> findAllByStatus(@Param("status") PublishStatus status, Pageable pageable);

    @Query("""
        SELECT si FROM SectionItem si
        JOIN FETCH si.section s
        WHERE s.course.id = :courseId
          AND si.isDeleted = false
          AND s.isDeleted = false
        ORDER BY s.sortOrder ASC, si.sortOrder ASC
        """)
    List<SectionItem> findAllByCourseIdAndNotDeleted(@Param("courseId") UUID courseId);

    @Query("""
        SELECT COUNT(si) FROM SectionItem si
        JOIN si.section cs
        WHERE cs.course.id = :courseId
          AND si.isDeleted = false
          AND si.previewEnabled = true
          AND si.status = :published
          AND cs.isDeleted = false
          AND si.itemType IN :previewableTypes
          AND cs.status IN (:published, com.fuzentrix.backend.enums.PublishStatus.PENDING_DELETE)
          AND (si.availableAt IS NULL OR si.availableAt <= :now)
        """)
    long countPreviewEnabledByCourseId(
            @Param("courseId") UUID courseId,
            @Param("published") PublishStatus published,
            @Param("previewableTypes") Collection<ItemType> previewableTypes,
            @Param("now") OffsetDateTime now);
}
