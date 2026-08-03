package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.ReviewLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ReviewLogRepository extends JpaRepository<ReviewLog, Long> {

    @Query("""
            SELECT rl FROM ReviewLog rl
            WHERE rl.course.id = :courseId
            ORDER BY rl.createdAt DESC
            """)
    Page<ReviewLog> findByCourseIdOrderByCreatedAtDesc(
            @Param("courseId") UUID courseId,
            Pageable pageable);

    @Query("""
            SELECT rl FROM ReviewLog rl
            WHERE rl.item.id = :itemId
            ORDER BY rl.createdAt DESC
            """)
    Page<ReviewLog> findByItemIdOrderByCreatedAtDesc(
            @Param("itemId") Long itemId,
            Pageable pageable);

    Optional<ReviewLog> findTopByItemIdOrderByCreatedAtDesc(Long itemId);

    @Query("""
            SELECT rl FROM ReviewLog rl
            WHERE rl.item.id IN :itemIds
              AND rl.newStatus = com.fuzentrix.backend.enums.PublishStatus.NEEDS_REVISION
            ORDER BY rl.item.id ASC, rl.createdAt DESC
            """)
    List<ReviewLog> findNeedsRevisionLogsByItemIds(@Param("itemIds") Collection<Long> itemIds);
}
