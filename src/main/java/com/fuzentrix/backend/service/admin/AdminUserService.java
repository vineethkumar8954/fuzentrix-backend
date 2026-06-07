package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.request.admin.AdminCreateUserRequest;
import com.fuzentrix.backend.dto.request.admin.AdminUserStatusRequest;
import com.fuzentrix.backend.dto.response.admin.AdminCreateUserResponse;
import com.fuzentrix.backend.dto.response.admin.AdminUserDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminUserSummaryResponse;
import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserProfile;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.AdminAuditLogRepository;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.repository.RoleRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.repository.UserProfileRepository;
import com.fuzentrix.backend.repository.UserSessionRepository;
import com.fuzentrix.backend.service.PublicUserIdService;
import com.fuzentrix.backend.service.mail.OtpMailService;
import com.fuzentrix.backend.util.IdentityNormalizationUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "email", "isActive");
    private static final String SUPER_ADMIN_ROLE = "SUPER_ADMIN";
    private static final String PUBLIC_USER_ID_PATTERN = "^FZ\\d{4}[A-Z0-9]{4}$";
    private static final String TEMP_PASSWORD_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final RoleRepository roleRepository;
    private final UserSessionRepository userSessionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AdminAuditLogRepository adminAuditLogRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final PasswordEncoder passwordEncoder;
    private final AdminAuditLogService auditLogService;
    private final OtpMailService otpMailService;
    private final PublicUserIdService publicUserIdService;

    @Transactional(readOnly = true)
    public Page<AdminUserSummaryResponse> listUsers(
            String search, String role, Boolean isActive,
            int page, int size, String sortBy, String sortDir, String ipAddress) {

        if (!ALLOWED_SORT_FIELDS.contains(sortBy)) {
            throw new BadRequestException("Invalid sortBy: " + sortBy + ". Allowed: " + ALLOWED_SORT_FIELDS);
        }
        Sort sort = Sort.by(sortDir.equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC, sortBy);
        Pageable pageable = PageRequest.of(page, size, sort);

        Page<User> users = userRepository.findAll(buildUserSpec(search, role, isActive), pageable);

        return users.map(u -> {
            UserProfile profile = u.getUserProfile();
            return AdminUserSummaryResponse.builder()
                    .userId(u.getId())
                    .publicUserId(u.getPublicUserId())
                    .email(u.getEmail())
                    .fullName(profile != null ? profile.getFullName() : null)
                    .mobileNumber(profile != null ? profile.getMobileNumber() : null)
                    .headline(profile != null ? profile.getHeadline() : null)
                    .avatarImgKey(profile != null ? profile.getAvatarImgKey() : null)
                    .roles(u.getRoles().stream().map(Role::getName).collect(Collectors.toList()))
                    .isActive(u.getIsActive())
                    .createdAt(u.getCreatedAt())
                    .build();
        });
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse getUserDetail(UUID userId) {
        User user = userRepository.findByIdWithAuthorities(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return buildDetailResponse(user);
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse lookupUserByIdentity(String identity) {
        if (identity == null || identity.isBlank()) {
            throw new BadRequestException("identity is required");
        }

        String trimmed = identity.trim();
        if (isPublicUserId(trimmed)) {
            User user = userRepository.findByPublicUserIdWithProfile(normalizePublicUserId(trimmed))
                    .orElseThrow(() -> new ResourceNotFoundException("User not found"));
            user.getRoles().size();
            user.getUserPermissions().size();
            return buildDetailResponse(user);
        }

        List<User> matches;
        if (trimmed.contains("@")) {
            matches = userRepository.findAllByExactEmailWithProfileAndRoles(
                    IdentityNormalizationUtil.normalizeEmail(trimmed));
        } else {
            matches = userRepository.findAllByExactMobileWithProfileAndRoles(
                    IdentityNormalizationUtil.normalizeIndianMobile(trimmed));
        }

        if (matches.isEmpty()) {
            throw new ResourceNotFoundException("User not found");
        }
        if (matches.size() > 1) {
            throw new ConflictException("Multiple users matched this identity");
        }

        return buildDetailResponse(matches.get(0));
    }

    @Transactional
    public AdminCreateUserResponse createUser(
            AdminCreateUserRequest req, UUID actorId, boolean isSuperAdmin, String ipAddress) {

        String normalizedEmail = req.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email already in use");
        }

        validateRoleNameForCreate(req.getRoleName(), isSuperAdmin);

        if (!req.isSendWelcomeEmail() && !isSuperAdmin) {
            throw new AccessDeniedException("Only SUPER_ADMIN can create users without sending a welcome email");
        }

        Role role = loadRoleByName(req.getRoleName());
        String tempPassword = generateTempPassword();

        User user = User.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(tempPassword))
                .publicUserId(publicUserIdService.generateUniquePublicUserId(OffsetDateTime.now()))
                .isActive(true)
                .build();
        user.getRoles().add(role);
        user = userRepository.save(user);

        UserProfile profile = UserProfile.builder()
                .user(user)
                .fullName(req.getFullName())
                .build();
        userProfileRepository.save(profile);

        AdminUserDetailResponse detail = getUserDetail(user.getId());

        if (req.isSendWelcomeEmail()) {
            otpMailService.sendWelcomeEmail(normalizedEmail, req.getFullName(), tempPassword);
            auditLogService.log(actorId, "USER_CREATED", "USER", user.getId().toString(),
                    Map.of("roleName", role.getName(), "emailSent", true), ipAddress);
            return AdminCreateUserResponse.builder()
                    .user(detail)
                    .temporaryPassword(null)
                    .build();
        } else {
            auditLogService.log(actorId, "USER_CREATED", "USER", user.getId().toString(),
                    Map.of("roleName", role.getName(), "emailSent", false), ipAddress);
            return AdminCreateUserResponse.builder()
                    .user(detail)
                    .temporaryPassword(tempPassword)
                    .build();
        }
    }

    @Transactional
    public AdminUserDetailResponse updateUserStatus(
            UUID userId, AdminUserStatusRequest req, UUID actorId, boolean isSuperAdmin, String ipAddress) {

        String action = req.getAction();
        if (!action.equals("DEACTIVATE") && !action.equals("REACTIVATE")) {
            throw new BadRequestException("Invalid action: " + action + ". Allowed: DEACTIVATE, REACTIVATE");
        }
        if (userId.equals(actorId)) {
            throw new BadRequestException("Cannot change your own account status");
        }

        User target = userRepository.findByIdWithAuthorities(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        boolean targetIsSuperAdmin = target.getRoles().stream()
                .anyMatch(r -> SUPER_ADMIN_ROLE.equals(r.getName()));
        if (targetIsSuperAdmin && !isSuperAdmin) {
            throw new AccessDeniedException("Only SUPER_ADMIN can modify SUPER_ADMIN users");
        }

        OffsetDateTime now = OffsetDateTime.now();
        if (action.equals("DEACTIVATE")) {
            if (req.getReason() == null || req.getReason().isBlank()) {
                throw new BadRequestException("Reason is required for DEACTIVATE");
            }
            target.setIsActive(false);
            userSessionRepository.revokeAllActiveSessionsForUser(userId, now);
            auditLogService.log(actorId, "USER_DEACTIVATED", "USER", userId.toString(),
                    Map.of("reason", req.getReason()), ipAddress);
        } else {
            target.setIsActive(true);
            Map<String, Object> meta = new HashMap<>();
            if (req.getReason() != null) meta.put("reason", req.getReason());
            auditLogService.log(actorId, "USER_REACTIVATED", "USER", userId.toString(), meta, ipAddress);
        }
        userRepository.save(target);
        return buildDetailResponse(target);
    }

    @Transactional
    public void hardDeleteUser(UUID userId, UUID actorId, String ipAddress) {
        if (userId.equals(actorId)) {
            throw new BadRequestException("Cannot delete own account");
        }
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (userRepository.hasActiveOrCompletedEnrollments(userId,
                List.of(com.fuzentrix.backend.enums.EnrollmentStatus.ACTIVE,
                        com.fuzentrix.backend.enums.EnrollmentStatus.COMPLETED))) {
            throw new ConflictException("User has active or completed enrollments");
        }
        if (userRepository.hasNonDeletedCourseAuthorship(userId)) {
            throw new ConflictException("User is author of one or more courses");
        }
        if (adminAuditLogRepository.existsByActorId(userId)) {
            throw new ConflictException("User has admin audit history and cannot be deleted");
        }
        if (mediaAssetRepository.existsByUploadedByAndIsDeletedFalse(userId)) {
            throw new ConflictException("User has uploaded media assets and cannot be deleted");
        }

        Map<String, Object> beforeData = Map.of(
                "userId", userId.toString(),
                "email", user.getEmail(),
                "roles", user.getRoles().stream().map(Role::getName).collect(Collectors.toList()));

        auditLogService.log(actorId, "USER_HARD_DELETED", "USER", userId.toString(),
                Map.of(), beforeData, null, ipAddress);

        userRepository.delete(user);
    }

    // --- helpers ---

    private AdminUserDetailResponse buildDetailResponse(User user) {
        UserProfile profile = userProfileRepository.findByUserId(user.getId()).orElse(null);
        long enrollmentCount = enrollmentRepository.countByUserId(user.getId());
        long activeSessionCount = userSessionRepository
                .countByUserIdAndIsRevokedFalseAndExpiresAtAfter(user.getId(), OffsetDateTime.now());

        List<AdminUserDetailResponse.PermissionOverrideDto> overrides = user.getUserPermissions().stream()
                .map(up -> AdminUserDetailResponse.PermissionOverrideDto.builder()
                        .permissionName(up.getPermission().getName())
                        .isGranted(Boolean.TRUE.equals(up.getIsGranted()))
                        .build())
                .collect(Collectors.toList());
        Set<String> rolePermissions = user.getRoles().stream()
                .flatMap(role -> role.getPermissions().stream())
                .map(permission -> permission.getName())
                .collect(Collectors.toSet());
        Set<String> effectivePermissions = new java.util.HashSet<>(rolePermissions);
        for (AdminUserDetailResponse.PermissionOverrideDto override : overrides) {
            if (override.isGranted()) {
                effectivePermissions.add(override.getPermissionName());
            } else {
                effectivePermissions.remove(override.getPermissionName());
            }
        }

        return AdminUserDetailResponse.builder()
                .userId(user.getId())
                .publicUserId(user.getPublicUserId())
                .email(user.getEmail())
                .isActive(user.getIsActive())
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .fullName(profile != null ? profile.getFullName() : null)
                .headline(profile != null ? profile.getHeadline() : null)
                .bio(profile != null ? profile.getBio() : null)
                .mobileNumber(profile != null ? profile.getMobileNumber() : null)
                .avatarImgKey(profile != null ? profile.getAvatarImgKey() : null)
                .roles(user.getRoles().stream().map(Role::getName).collect(Collectors.toList()))
                .rolePermissions(rolePermissions.stream().sorted().toList())
                .effectivePermissions(effectivePermissions.stream().sorted().toList())
                .permissionOverrides(overrides)
                .enrollmentCount(enrollmentCount)
                .activeSessionCount(activeSessionCount)
                .build();
    }

    private void validateRoleNameForCreate(String roleName, boolean isSuperAdmin) {
        String normalizedRoleName = normalizeRoleName(roleName);
        if (!isSuperAdmin && (SUPER_ADMIN_ROLE.equals(normalizedRoleName) || "ADMIN".equals(normalizedRoleName))) {
            throw new AccessDeniedException("Only SUPER_ADMIN can create ADMIN or SUPER_ADMIN users");
        }
    }

    private Role loadRoleByName(String name) {
        String normalizedRoleName = normalizeRoleName(name);
        return roleRepository.findByName(normalizedRoleName)
                .orElseThrow(() -> new BadRequestException("Unknown role: " + normalizedRoleName));
    }

    private String normalizeRoleName(String roleName) {
        if (roleName == null || roleName.isBlank()) {
            throw new BadRequestException("Role name is required");
        }
        return roleName.trim().toUpperCase();
    }

    private Specification<User> buildUserSpec(String search, String role, Boolean isActive) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (search != null && !search.isBlank()) {
                Join<Object, Object> profile = root.join("userProfile", JoinType.LEFT);
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("publicUserId")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern),
                        cb.like(cb.lower(profile.get("fullName")), pattern),
                        cb.like(profile.get("mobileNumber"), "%" + search.trim() + "%")
                ));
            }

            if (role != null) {
                Join<Object, Object> roles = root.join("roles", JoinType.LEFT);
                predicates.add(cb.equal(roles.get("name"), role));
            }

            if (isActive != null) {
                predicates.add(cb.equal(root.get("isActive"), isActive));
            }

            if (query != null) query.distinct(true);
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private boolean isPublicUserId(String identity) {
        return normalizePublicUserId(identity).matches(PUBLIC_USER_ID_PATTERN);
    }

    private String normalizePublicUserId(String identity) {
        return identity.trim().toUpperCase(Locale.ROOT);
    }

    private String generateTempPassword() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(TEMP_PASSWORD_CHARS.charAt(random.nextInt(TEMP_PASSWORD_CHARS.length())));
        }
        return sb.toString();
    }
}
