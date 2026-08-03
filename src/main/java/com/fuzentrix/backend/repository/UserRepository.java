package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import java.util.Collection;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByPublicUserId(String publicUserId);

    @Query("""
            SELECT DISTINCT u
            FROM User u
            LEFT JOIN FETCH u.userProfile
            WHERE u.id IN :userIds
            """)
    List<User> findAllByIdsWithProfile(@Param("userIds") Collection<UUID> userIds);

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
            LEFT JOIN FETCH u.userPermissions userPerm
            LEFT JOIN FETCH userPerm.permission
            WHERE LOWER(u.email) = LOWER(:email)
            """)
    Optional<User> findByEmailWithAuthorities(@Param("email") String email);

    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.roles r
            LEFT JOIN FETCH r.permissions
            LEFT JOIN FETCH u.userPermissions up
            LEFT JOIN FETCH up.permission
            LEFT JOIN FETCH u.userProfile
            WHERE LOWER(u.email) = LOWER(:email)
            """)
    List<User> findAllByExactEmailWithProfileAndRoles(@Param("email") String email);

    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.roles r
            LEFT JOIN FETCH r.permissions
            LEFT JOIN FETCH u.userPermissions userPerm
            LEFT JOIN FETCH userPerm.permission
            LEFT JOIN FETCH u.userProfile profile
            WHERE profile.mobileNumber = :mobileNumber
            """)
    List<User> findAllByExactMobileWithProfileAndRoles(@Param("mobileNumber") String mobileNumber);

    @Query("""
            SELECT u FROM User u
            LEFT JOIN FETCH u.userProfile profile
            WHERE u.publicUserId = :publicUserId
            """)
    Optional<User> findByPublicUserIdWithProfile(@Param("publicUserId") String publicUserId);

    @Query("""
            SELECT DISTINCT u FROM User u
            LEFT JOIN FETCH u.roles r
            LEFT JOIN FETCH r.permissions
            LEFT JOIN FETCH u.userPermissions up
            LEFT JOIN FETCH up.permission
            WHERE u.id = :userId
            """)
    Optional<User> findByIdWithAuthorities(@Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT u FROM User u
            WHERE u.id = :userId
            """)
    Optional<User> findByIdForUpdate(@Param("userId") UUID userId);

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
