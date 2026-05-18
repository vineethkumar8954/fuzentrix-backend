package com.fuzentrix.backend.controller.admin;

import com.fuzentrix.backend.dto.response.admin.AdminPermissionResponse;
import com.fuzentrix.backend.dto.response.admin.AdminRoleDetailResponse;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.service.admin.AdminRolePermissionService;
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
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminRoleController {

    private final AdminRolePermissionService rolePermissionService;

    @GetMapping("/roles")
    public ResponseEntity<ApiResult<List<AdminRoleDetailResponse>>> listRoles() {
        return ResponseEntity.ok(ApiResult.ok(rolePermissionService.listRoles()));
    }

    @GetMapping("/permissions")
    public ResponseEntity<ApiResult<List<AdminPermissionResponse>>> listPermissions() {
        return ResponseEntity.ok(ApiResult.ok(rolePermissionService.listPermissions()));
    }
}
