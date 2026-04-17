package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface RolePermissionRepository extends JpaRepository<Role, Long> {

    // Checks if any role assigned to the user grants the named permission
    @Query("""
        SELECT COUNT(rp) > 0
        FROM User u
        JOIN u.roles r
        JOIN r.permissions p
        WHERE u.id = :userId AND p.name = :permissionName
        """)
    boolean existsByUserIdAndPermissionName(
            @Param("userId") UUID userId,
            @Param("permissionName") String permissionName);
}
