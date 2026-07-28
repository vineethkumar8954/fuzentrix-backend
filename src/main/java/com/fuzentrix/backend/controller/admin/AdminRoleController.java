package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.response.admin.AdminPermissionResponse;
import com.fuzentrix.backend.dto.response.admin.AdminRoleDetailResponse;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.service.admin.AdminRolePermissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('USER_MANAGE')")
@Tag(name = "Admin - Roles & Permissions", description = "Read-only reference data for roles and permissions")
public class AdminRoleController {

    private final AdminRolePermissionService rolePermissionService;

    @Operation(summary = "List roles", description = "Returns all roles with their assigned permissions.")
    @ApiResponse(responseCode = "200", description = "Roles returned")
    @GetMapping("/roles")
    public ResponseEntity<ApiResult<List<AdminRoleDetailResponse>>> listRoles() {
        return ResponseEntity.ok(ApiResult.ok(rolePermissionService.listRoles()));
    }

    @Operation(summary = "List permissions", description = "Returns all system permissions available for assignment.")
    @ApiResponse(responseCode = "200", description = "Permissions returned")
    @GetMapping("/permissions")
    public ResponseEntity<ApiResult<List<AdminPermissionResponse>>> listPermissions() {
        return ResponseEntity.ok(ApiResult.ok(rolePermissionService.listPermissions()));
    }
}
