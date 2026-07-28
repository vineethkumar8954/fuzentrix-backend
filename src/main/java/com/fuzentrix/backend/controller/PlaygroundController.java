package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.dto.common.ApiRequest;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.dto.request.student.CreatePlaygroundRequest;
import com.fuzentrix.backend.dto.request.student.SavePlaygroundRequest;
import com.fuzentrix.backend.dto.response.student.CodePlaygroundResponse;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.service.student.CodePlaygroundService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/student/playgrounds")
@RequiredArgsConstructor
@Tag(name = "Code Playground", description = "Personal code playgrounds for students")
public class PlaygroundController {

    private final CodePlaygroundService playgroundService;

    @GetMapping
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    public ResponseEntity<ApiResult<List<CodePlaygroundResponse>>> list(
            @AuthenticationPrincipal CustomUserDetails currentUser) {
        List<CodePlaygroundResponse> data = playgroundService.list(currentUser.getId());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Playgrounds fetched").build());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    public ResponseEntity<ApiResult<CodePlaygroundResponse>> create(
            @Valid @RequestBody ApiRequest<CreatePlaygroundRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser) {
        CodePlaygroundResponse data = playgroundService.create(currentUser.getId(), request.getInputData());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResult.created(data).toBuilder()
                        .requestToken(request.getRequestToken())
                        .message("Playground created").build());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    public ResponseEntity<ApiResult<CodePlaygroundResponse>> get(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails currentUser) {
        CodePlaygroundResponse data = playgroundService.get(currentUser.getId(), id);
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .message("Playground fetched").build());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    public ResponseEntity<ApiResult<CodePlaygroundResponse>> save(
            @PathVariable Long id,
            @Valid @RequestBody ApiRequest<SavePlaygroundRequest> request,
            @AuthenticationPrincipal CustomUserDetails currentUser) {
        CodePlaygroundResponse data = playgroundService.save(currentUser.getId(), id, request.getInputData());
        return ResponseEntity.ok(ApiResult.ok(data).toBuilder()
                .requestToken(request.getRequestToken())
                .message("Playground saved").build());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('COURSE_ACCESS')")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails currentUser) {
        playgroundService.delete(currentUser.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
