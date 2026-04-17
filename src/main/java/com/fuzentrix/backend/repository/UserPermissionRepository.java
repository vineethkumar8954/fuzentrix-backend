package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.UserPermission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserPermissionRepository extends JpaRepository<UserPermission, Long> {

    @Query("SELECT up FROM UserPermission up WHERE up.user.id = :userId AND up.permission.name = :permissionName")
    Optional<UserPermission> findByUserIdAndPermissionName(
            @Param("userId") UUID userId,
            @Param("permissionName") String permissionName);
}
