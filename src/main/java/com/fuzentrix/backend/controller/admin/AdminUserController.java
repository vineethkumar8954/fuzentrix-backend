package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.request.admin.AdminAssignRolesRequest;
import com.fuzentrix.backend.dto.request.admin.AdminCreateUserRequest;
import com.fuzentrix.backend.dto.request.admin.AdminStartUserViewRequest;
import com.fuzentrix.backend.dto.request.admin.AdminSetPermissionOverrideRequest;
import com.fuzentrix.backend.dto.request.admin.AdminUserStatusRequest;
import com.fuzentrix.backend.dto.response.admin.AdminCreateUserResponse;
import com.fuzentrix.backend.dto.response.admin.AdminUserDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminUserPermissionsResponse;
import com.fuzentrix.backend.dto.response.admin.AdminUserSummaryResponse;
import com.fuzentrix.backend.dto.response.admin.AdminUserViewSessionResponse;
import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.admin.AdminRolePermissionService;
import com.fuzentrix.backend.service.admin.AdminUserService;
import com.fuzentrix.backend.service.admin.AdminUserViewSessionService;
import com.fuzentrix.backend.util.AdminPrincipalHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('USER_MANAGE')")
@Validated
public class AdminUserController {

    private final AdminUserService adminUserService;
    private final AdminRolePermissionService adminRolePermissionService;
    private final AdminUserViewSessionService adminUserViewSessionService;
    private final AdminPrincipalHelper principalHelper;

    @GetMapping
    public ResponseEntity<ApiResult<Page<AdminUserSummaryResponse>>> listUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            HttpServletRequest httpRequest) {

        String ip = principalHelper.getIpAddress(httpRequest);
        Page<AdminUserSummaryResponse> result = adminUserService.listUsers(
                search, role, isActive, page, size, sortBy, sortDir, ip);
        return ResponseEntity.ok(ApiResult.ok(result));
    }

    @GetMapping("/lookup")
    public ResponseEntity<ApiResult<AdminUserDetailResponse>> lookupUser(
            @RequestParam String identity) {

        return ResponseEntity.ok(ApiResult.ok(adminUserService.lookupUserByIdentity(identity)));
    }

    @GetMapping("/{userId}")
    public ResponseEntity<ApiResult<AdminUserDetailResponse>> getUserDetail(
            @PathVariable UUID userId) {

        return ResponseEntity.ok(ApiResult.ok(adminUserService.getUserDetail(userId)));
    }

    @PostMapping
    public ResponseEntity<ApiResult<AdminCreateUserResponse>> createUser(
            @RequestBody @Valid ApiRequest<AdminCreateUserRequest> request,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        boolean isSuperAdmin = principalHelper.isSuperAdmin(authentication);
        String ip = principalHelper.getIpAddress(httpRequest);
        AdminCreateUserResponse response = adminUserService.createUser(
                request.getInputData(), principalHelper.getActorId(authentication), isSuperAdmin, ip);
        return ResponseEntity.status(201).body(ApiResult.created(response));
    }

    @PatchMapping("/{userId}/status")
    public ResponseEntity<ApiResult<AdminUserDetailResponse>> updateUserStatus(
            @PathVariable UUID userId,
            @RequestBody @Valid ApiRequest<AdminUserStatusRequest> request,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        boolean isSuperAdmin = principalHelper.isSuperAdmin(authentication);
        String ip = principalHelper.getIpAddress(httpRequest);
        AdminUserDetailResponse response = adminUserService.updateUserStatus(
                userId, request.getInputData(), principalHelper.getActorId(authentication), isSuperAdmin, ip);
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @DeleteMapping("/{userId}")
    public ResponseEntity<ApiResult<Void>> deleteUser(
            @PathVariable UUID userId,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        if (!principalHelper.isSuperAdmin(authentication)) {
            throw new AccessDeniedException("SUPER_ADMIN required for permanent delete");
        }
        String ip = principalHelper.getIpAddress(httpRequest);
        adminUserService.hardDeleteUser(userId, principalHelper.getActorId(authentication), ip);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true).statusCode(200).message("User deleted").build());
    }

    @PutMapping("/{userId}/roles")
    public ResponseEntity<ApiResult<AdminUserDetailResponse>> assignRoles(
            @PathVariable UUID userId,
            @RequestBody @Valid ApiRequest<AdminAssignRolesRequest> request,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        boolean isSuperAdmin = principalHelper.isSuperAdmin(authentication);
        String ip = principalHelper.getIpAddress(httpRequest);
        AdminUserDetailResponse response = adminRolePermissionService.assignRoles(
                userId, request.getInputData().getRoleName(), principalHelper.getActorId(authentication), isSuperAdmin, ip);
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @GetMapping("/{userId}/permissions")
    public ResponseEntity<ApiResult<AdminUserPermissionsResponse>> getUserPermissions(
            @PathVariable UUID userId) {

        return ResponseEntity.ok(ApiResult.ok(adminRolePermissionService.getUserPermissions(userId)));
    }

    @PutMapping("/{userId}/permissions/{permissionName}")
    public ResponseEntity<ApiResult<AdminUserPermissionsResponse>> setPermissionOverride(
            @PathVariable UUID userId,
            @PathVariable String permissionName,
            @RequestBody @Valid ApiRequest<AdminSetPermissionOverrideRequest> request,
            HttpServletRequest httpRequest,
            Authentication authentication) {

        boolean isSuperAdmin = principalHelper.isSuperAdmin(authentication);
        String ip = principalHelper.getIpAddress(httpRequest);
        AdminUserPermissionsResponse response = adminRolePermissionService.setPermissionOverride(
                userId, permissionName, request.getInputData().getIsGranted(),
                principalHelper.getActorId(authentication), isSuperAdmin, ip);
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @PostMapping("/{userId}/view-as")
    public ResponseEntity<ApiResult<AdminUserViewSessionResponse>> startUserViewSession(
            @PathVariable UUID userId,
            @RequestBody @Valid ApiRequest<AdminStartUserViewRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        String ip = principalHelper.getIpAddress(httpRequest);
        AdminUserViewSessionResponse response = adminUserViewSessionService.start(
                userId,
                request.getInputData().getPurpose(),
                currentUser,
                ip,
                httpResponse
        );
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @PostMapping("/view-as/end")
    public ResponseEntity<ApiResult<Void>> endUserViewSession(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        String ip = principalHelper.getIpAddress(httpRequest);
        adminUserViewSessionService.end(currentUser, ip, httpResponse);
        return ResponseEntity.ok(ApiResult.<Void>builder()
                .success(true)
                .statusCode(200)
                .message("User view session ended")
                .build());
    }
}
