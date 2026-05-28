package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.UserPermission;
import com.fuzentrix.backend.entity.UserPermissionId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserPermissionRepository extends JpaRepository<UserPermission, UserPermissionId> {

    @Query("SELECT up FROM UserPermission up WHERE up.user.id = :userId AND up.permission.name = :permissionName")
    Optional<UserPermission> findByUserIdAndPermissionName(
            @Param("userId") UUID userId,
            @Param("permissionName") String permissionName);

    @Modifying
    @Query("DELETE FROM UserPermission up WHERE up.user.id = :userId AND up.permission.name = :permName")
    void deleteByUserIdAndPermissionName(
            @Param("userId") UUID userId,
            @Param("permName") String permName);

    @Query("SELECT up FROM UserPermission up LEFT JOIN FETCH up.permission WHERE up.user.id = :userId")
    List<UserPermission> findAllWithPermissionByUserId(@Param("userId") UUID userId);

    // Native upsert — bypasses JPA entity lifecycle for the @EmbeddedId + @MapsId combination
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO user_permissions (user_id, permission_id, is_granted)
            VALUES (:userId, :permissionId, :isGranted)
            ON CONFLICT (user_id, permission_id) DO UPDATE SET is_granted = :isGranted
            """)
    void upsertPermissionOverride(
            @Param("userId") UUID userId,
            @Param("permissionId") Long permissionId,
            @Param("isGranted") boolean isGranted);
}
