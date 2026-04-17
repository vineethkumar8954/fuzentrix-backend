package com.fuzentrix.backend.security;

import com.fuzentrix.backend.entity.UserPermission;
import com.fuzentrix.backend.repository.RolePermissionRepository;
import com.fuzentrix.backend.repository.UserPermissionRepository;
import com.fuzentrix.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class PermissionResolver {

    private final UserPermissionRepository userPermissionRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final UserRepository userRepository;

    /**
     * Checks if a user holds a specific permission.
     *
     * Resolution order:
     * 1. user_permissions table — explicit grant/deny override per user
     * 2. role_permissions — via user's assigned roles
     */
    public boolean hasPermission(UUID userId, String permissionName) {
        Optional<UserPermission> override = userPermissionRepository
                .findByUserIdAndPermissionName(userId, permissionName);
        if (override.isPresent()) {
            return override.get().getIsGranted();
        }
        return rolePermissionRepository.existsByUserIdAndPermissionName(userId, permissionName);
    }

    /**
     * Checks if a user has a specific role by name.
     * Used by CourseAuthorizationHelper to allow admins to bypass the owner check.
     */
    public boolean hasRole(UUID userId, String roleName) {
        return userRepository.existsByIdAndRolesName(userId, roleName);
    }
}
