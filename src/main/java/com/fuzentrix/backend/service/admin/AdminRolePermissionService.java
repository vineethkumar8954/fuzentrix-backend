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

    private static final Set<String> ADMIN_LEVEL_ROLES = Set.of("ADMIN", "SUPER_ADMIN");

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
            UUID userId, List<String> roleNames, UUID actorId, boolean isSuperAdmin, String ipAddress) {

        User target = userRepository.findByIdWithAuthorities(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        boolean targetIsAdmin = target.getRoles().stream()
                .anyMatch(r -> ADMIN_LEVEL_ROLES.contains(r.getName()));
        if (targetIsAdmin && !isSuperAdmin) {
            throw new AccessDeniedException("ADMIN cannot modify ADMIN or SUPER_ADMIN users");
        }

        if (!isSuperAdmin) {
            for (String name : roleNames) {
                if (ADMIN_LEVEL_ROLES.contains(name)) {
                    throw new AccessDeniedException("ADMIN cannot assign ADMIN or SUPER_ADMIN roles");
                }
            }
        }

        List<Role> newRoles = loadRolesByNames(roleNames);

        List<String> previousRoles = target.getRoles().stream()
                .map(Role::getName)
                .collect(Collectors.toList());

        target.getRoles().clear();
        target.getRoles().addAll(newRoles);
        userRepository.save(target);

        List<String> newRoleNames = newRoles.stream().map(Role::getName).collect(Collectors.toList());
        auditLogService.log(actorId, "ROLE_ASSIGNED", "USER", userId.toString(),
                Map.of(),
                Map.of("roles", previousRoles),
                Map.of("roles", newRoleNames),
                ipAddress);

        return adminUserService.getUserDetail(userId);
    }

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
                .rolePermissions(new ArrayList<>(rolePermissions))
                .effectivePermissions(new ArrayList<>(effective))
                .overrides(overrideDtos)
                .build();
    }

    @Transactional
    public AdminUserPermissionsResponse setPermissionOverride(
            UUID userId, String permissionName, Boolean isGranted, UUID actorId, String ipAddress) {

        userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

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

    private List<Role> loadRolesByNames(List<String> names) {
        List<Role> roles = roleRepository.findByNameIn(names);
        if (roles.size() != names.size()) {
            Set<String> found = roles.stream().map(Role::getName).collect(Collectors.toSet());
            String missing = names.stream().filter(n -> !found.contains(n))
                    .collect(Collectors.joining(", "));
            throw new BadRequestException("Unknown role: " + missing);
        }
        return roles;
    }
}
