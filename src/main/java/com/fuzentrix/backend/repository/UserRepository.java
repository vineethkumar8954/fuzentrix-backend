package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    // Used by PermissionResolver.hasRole() — traverses User.roles collection
    boolean existsByIdAndRolesName(UUID userId, String roleName);

    /**
     * Fetches a user with all authority-related associations eagerly loaded in a single query,
     * eliminating the N+1 problem that arises when loading roles → permissions → userPermissions
     * in separate lazy fetches.
     *
     * <p>Use this method in {@link com.fuzentrix.backend.security.CustomUserDetailsService}
     * to correctly build the {@link org.springframework.security.core.userdetails.UserDetails} object.
     */
    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.roles r
            LEFT JOIN FETCH r.permissions
            LEFT JOIN FETCH u.userPermissions up
            LEFT JOIN FETCH up.permission
            WHERE LOWER(u.email) = LOWER(:email)
            """)
    Optional<User> findByEmailWithAuthorities(@Param("email") String email);

    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.roles r
            LEFT JOIN FETCH r.permissions
            LEFT JOIN FETCH u.userPermissions up
            LEFT JOIN FETCH up.permission
            WHERE u.id = :userId
            """)
    Optional<User> findByIdWithAuthorities(@Param("userId") UUID userId);

    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN u.roles r
            LEFT JOIN FETCH u.userProfile up
            WHERE (:search IS NULL OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(up.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR up.mobileNumber LIKE CONCAT('%', :search, '%'))
              AND (:role IS NULL OR r.name = :role)
              AND (:isActive IS NULL OR u.isActive = :isActive)
            """)
    Page<User> findAdminUserList(
            @Param("search") String search,
            @Param("role") String role,
            @Param("isActive") Boolean isActive,
            Pageable pageable);

    @Query("SELECT COUNT(e) > 0 FROM Enrollment e WHERE e.user.id = :userId AND e.status IN :statuses")
    boolean hasActiveOrCompletedEnrollments(
            @Param("userId") UUID userId,
            @Param("statuses") java.util.List<EnrollmentStatus> statuses);

    @Query("""
            SELECT COUNT(c) > 0 FROM Course c
            WHERE c.author.id = :userId AND c.isDeleted = FALSE
            """)
    boolean hasNonDeletedCourseAuthorship(@Param("userId") UUID userId);
}
