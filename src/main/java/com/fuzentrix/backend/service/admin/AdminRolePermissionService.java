package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.response.admin.AdminPermissionResponse;
import com.fuzentrix.backend.dto.response.admin.AdminRoleDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminUserDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminUserPermissionsResponse;
import com.fuzentrix.backend.entity.Permission;
import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserPermission;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.PermissionRepository;
import com.fuzentrix.backend.repository.RoleRepository;
import com.fuzentrix.backend.repository.UserPermissionRepository;
import com.fuzentrix.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminRolePermissionService {

    private static final String SUPER_ADMIN_ROLE = "SUPER_ADMIN";

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRepository userRepository;
    private final UserPermissionRepository userPermissionRepository;
    private final AdminAuditLogService auditLogService;
    private final AdminUserService adminUserService;

    @Transactional(readOnly = true)
    public List<AdminRoleDetailResponse> listRoles() {
        return roleRepository.findAll().stream()
                .map(role -> AdminRoleDetailResponse.builder()
                        .id(role.getId())
                        .name(role.getName())
                        .description(role.getDescription())
                        .permissions(role.getPermissions().stream()
                                .map(Permission::getName)
                                .sorted()
                                .toList())
                        .build())
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AdminPermissionResponse> listPermissions() {
        return permissionRepository.findAll().stream()
                .map(perm -> AdminPermissionResponse.builder()
                        .id(perm.getId())
                        .name(perm.getName())
                        .build())
                .collect(Collectors.toList());
    }

    @Transactional
    public AdminUserDetailResponse assignRoles(
            UUID userId, String roleName, UUID actorId, boolean isSuperAdmin, String ipAddress) {

        User target = userRepository.findByIdWithAuthorities(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (userId.equals(actorId)) {
            throw new BadRequestException("Cannot change your own role");
        }

        boolean targetIsSuperAdmin = hasRole(target, SUPER_ADMIN_ROLE);
        if (targetIsSuperAdmin && !isSuperAdmin) {
            throw new AccessDeniedException("Only SUPER_ADMIN can modify SUPER_ADMIN users");
        }

        String normalizedRoleName = normalizeRoleName(roleName);
        if (!isSuperAdmin && (SUPER_ADMIN_ROLE.equals(normalizedRoleName) || "ADMIN".equals(normalizedRoleName))) {
            throw new AccessDeniedException("Only SUPER_ADMIN can assign ADMIN or SUPER_ADMIN roles");
        }

        Role newRole = loadRoleByName(normalizedRoleName);

        List<String> previousRoles = target.getRoles().stream()
                .map(Role::getName)
                .collect(Collectors.toList());

        target.getRoles().clear();
        target.getRoles().add(newRole);
        userRepository.save(target);

        auditLogService.log(actorId, "ROLE_ASSIGNED", "USER", userId.toString(),
                Map.of(),
                Map.of("roles", previousRoles),
                Map.of("role", newRole.getName()),
                ipAddress);

        return adminUserService.getUserDetail(userId);
    }

    private boolean hasRole(User user, String roleName) {
        return user.getRoles().stream().anyMatch(role -> roleName.equals(role.getName()));
    }

    @Transactional(readOnly = true)
    public AdminUserPermissionsResponse getUserPermissions(UUID userId) {
        User user = userRepository.findByIdWithAuthorities(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Set<String> rolePermissions = new HashSet<>();
        for (Role role : user.getRoles()) {
            for (Permission perm : role.getPermissions()) {
                rolePermissions.add(perm.getName());
            }
        }

        Set<String> effective = new HashSet<>(rolePermissions);
        List<AdminUserPermissionsResponse.OverrideDto> overrideDtos = new ArrayList<>();
        for (UserPermission up : userPermissionRepository.findAllWithPermissionByUserId(userId)) {
            String permName = up.getPermission().getName();
            overrideDtos.add(AdminUserPermissionsResponse.OverrideDto.builder()
                    .permissionName(permName)
                    .isGranted(Boolean.TRUE.equals(up.getIsGranted()))
                    .build());
            if (Boolean.TRUE.equals(up.getIsGranted())) {
                effective.add(permName);
            } else {
                effective.remove(permName);
            }
        }

        return AdminUserPermissionsResponse.builder()
                .userId(userId)
                .rolePermissions(rolePermissions.stream().sorted().toList())
                .effectivePermissions(effective.stream().sorted().toList())
                .overrides(overrideDtos)
                .build();
    }

    @Transactional
    public AdminUserPermissionsResponse setPermissionOverride(
            UUID userId, String permissionName, Boolean isGranted, UUID actorId, boolean isSuperAdmin, String ipAddress) {

        User target = userRepository.findByIdWithAuthorities(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (userId.equals(actorId)) {
            throw new BadRequestException("Cannot change your own permissions");
        }
        if (hasRole(target, SUPER_ADMIN_ROLE)) {
            throw new AccessDeniedException("SUPER_ADMIN permissions are managed by the role");
        }
        if (hasRole(target, "ADMIN") && !isSuperAdmin) {
            throw new AccessDeniedException("Only SUPER_ADMIN can override ADMIN permissions");
        }

        Permission permission = permissionRepository.findByName(permissionName)
                .orElseThrow(() -> new BadRequestException("Unknown permission: " + permissionName));

        if (isGranted == null) {
            userPermissionRepository.deleteByUserIdAndPermissionName(userId, permissionName);
            auditLogService.log(actorId, "PERMISSION_OVERRIDE_REMOVED", "PERMISSION", userId.toString(),
                    Map.of("permissionName", permissionName), ipAddress);
        } else {
            userPermissionRepository.upsertPermissionOverride(userId, permission.getId(), isGranted);
            auditLogService.log(actorId, "PERMISSION_OVERRIDE_SET", "PERMISSION", userId.toString(),
                    Map.of("permissionName", permissionName, "isGranted", isGranted), ipAddress);
        }

        return getUserPermissions(userId);
    }

    private Role loadRoleByName(String name) {
        return roleRepository.findByName(name)
                .orElseThrow(() -> new BadRequestException("Unknown role: " + name));
    }

    private String normalizeRoleName(String roleName) {
        if (roleName == null || roleName.isBlank()) {
            throw new BadRequestException("Role name is required");
        }
        return roleName.trim().toUpperCase();
    }
}
