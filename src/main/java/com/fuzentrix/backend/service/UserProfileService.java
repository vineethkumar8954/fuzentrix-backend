package com.fuzentrix.backend.service;

import com.fuzentrix.backend.dto.request.UpdateProfileRequest;
import com.fuzentrix.backend.dto.response.ProfileResponse;
import com.fuzentrix.backend.dto.response.PublicProfileResponse;
import com.fuzentrix.backend.dto.auth.CompleteSignupRequest;
import com.fuzentrix.backend.dto.auth.RegisterRequest;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserProfile;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.exception.NotFoundException;
import com.fuzentrix.backend.exception.StorageException;
import com.fuzentrix.backend.repository.UserProfileRepository;
import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.util.IdentityNormalizationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserProfileService {

    private static final long MAX_AVATAR_BYTES = 5L * 1024 * 1024;
    private static final String DATE_OF_BIRTH_KEY = "dateOfBirth";
    private static final String GENDER_KEY = "gender";
    private static final String LOCATION_KEY = "location";
    private static final String LINKEDIN_URL_KEY = "linkedinUrl";
    private static final String STUDENT_ID_KEY = "studentId";
    private static final String GRADUATION_YEAR_KEY = "graduationYear";
    private static final String EXPERIENCE_KEY = "experience";

    private final UserProfileRepository userProfileRepository;
    private final StorageService storageService;

    @Transactional
    public void createProfile(User user, RegisterRequest request) {
        UserProfile profile = UserProfile.builder()
            .user(user)
            .fullName(request.getFullName())
            .mobileNumber(request.getMobileNumber())
            .collegeName(request.getCollege())
            .degree(request.getDegree())
            .branch(request.getBranch())
            .semesterOrYear(request.getSemesterOrYear())
            .organization(request.getOrganization())
            .designation(request.getDesignation())
            .expertiseArea(request.getExpertiseArea())
            .build();

        userProfileRepository.save(profile);
    }

    @Transactional
    public void createProfile(User user, CompleteSignupRequest request, String mobileNumber) {
        UserProfile profile = UserProfile.builder()
                .user(user)
                .fullName(request.getFullName())
                .mobileNumber(mobileNumber)
                .collegeName(request.getCollege())
                .degree(request.getDegree())
                .branch(request.getBranch())
                .semesterOrYear(request.getSemesterOrYear())
                .organization(request.getOrganization())
                .designation(request.getDesignation())
                .expertiseArea(request.getExpertiseArea())
                .extendedData(request.getExtendedData())
                .build();

        userProfileRepository.save(profile);
    }

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(UUID userId) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Profile not found"));

        return buildProfileResponse(profile, null);
    }

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(CustomUserDetails userDetails) {
        UserProfile profile = userProfileRepository.findById(userDetails.getUser().getId())
                .orElseThrow(() -> new NotFoundException("Profile not found"));
        return buildProfileResponse(profile, userDetails);
    }

    @Transactional(readOnly = true)
    public PublicProfileResponse getPublicProfile(UUID userId) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Profile not found"));

        return PublicProfileResponse.builder()
                .userId(profile.getUserId())
                .fullName(profile.getFullName())
                .avatarUrl(getAvatarPresignedUrl(profile.getAvatarImgKey()))
                .headline(profile.getHeadline())
                .bio(profile.getBio())
                .collegeName(profile.getCollegeName())
                .degree(profile.getDegree())
                .build();
    }

    @Transactional
    public ProfileResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Profile not found"));

        if (request.getFullName() != null) {
            profile.setFullName(requireNonBlank(request.getFullName(), "Full name", 255));
        }
        if (request.getHeadline() != null) {
            profile.setHeadline(sanitizeOptional(request.getHeadline(), 255, "Headline"));
        }
        if (request.getBio() != null) {
            profile.setBio(sanitizeOptional(request.getBio(), 2000, "Bio"));
        }
        if (request.getMobileNumber() != null) {
            String normalizedMobile = normalizeMobileForUpdate(request.getMobileNumber(), userId);
            profile.setMobileNumber(normalizedMobile);
        }
        if (request.getCollegeName() != null) {
            profile.setCollegeName(sanitizeOptional(request.getCollegeName(), 255, "College name"));
        }
        if (request.getDegree() != null) {
            profile.setDegree(sanitizeOptional(request.getDegree(), 255, "Degree"));
        }
        if (request.getBranch() != null) {
            profile.setBranch(sanitizeOptional(request.getBranch(), 100, "Branch"));
        }
        if (request.getSemesterOrYear() != null) {
            profile.setSemesterOrYear(sanitizeOptional(request.getSemesterOrYear(), 50, "Semester/Year"));
        }
        if (request.getOrganization() != null) {
            profile.setOrganization(sanitizeOptional(request.getOrganization(), 255, "Organization"));
        }
        if (request.getDesignation() != null) {
            profile.setDesignation(sanitizeOptional(request.getDesignation(), 100, "Designation"));
        }
        if (request.getExpertiseArea() != null) {
            profile.setExpertiseArea(sanitizeOptional(request.getExpertiseArea(), 255, "Expertise area"));
        }

        Map<String, Object> extendedData = mergedExtendedData(profile, request.getExtendedData());
        applyExtendedField(extendedData, DATE_OF_BIRTH_KEY,
                normalizeDateOfBirth(request.getDateOfBirth()), request.getDateOfBirth() != null);
        applyExtendedField(extendedData, GENDER_KEY,
                sanitizeOptional(request.getGender(), 30, "Gender"), request.getGender() != null);
        applyExtendedField(extendedData, LOCATION_KEY,
                sanitizeOptional(request.getLocation(), 255, "Location"), request.getLocation() != null);
        applyExtendedField(extendedData, LINKEDIN_URL_KEY,
                normalizeLinkedinUrl(request.getLinkedinUrl()), request.getLinkedinUrl() != null);
        applyExtendedField(extendedData, STUDENT_ID_KEY,
                sanitizeOptional(request.getStudentId(), 100, "Student / Faculty ID"), request.getStudentId() != null);
        applyExtendedField(extendedData, GRADUATION_YEAR_KEY,
                normalizeGraduationYear(request.getGraduationYear()), request.getGraduationYear() != null);
        applyExtendedField(extendedData, EXPERIENCE_KEY,
                sanitizeOptional(request.getExperience(), 100, "Experience"), request.getExperience() != null);

        profile.setExtendedData(extendedData.isEmpty() ? null : extendedData);

        UserProfile savedProfile = userProfileRepository.save(profile);
        return buildProfileResponse(savedProfile, null);
    }

    @Transactional
    public ProfileResponse updateAvatar(UUID userId, MultipartFile file) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Profile not found"));

        if (file.getContentType() == null || !file.getContentType().startsWith("image/")) {
            throw new BadRequestException("Only image files are allowed");
        }
        if (file.getSize() <= 0) {
            throw new BadRequestException("Uploaded avatar is empty");
        }
        if (file.getSize() > MAX_AVATAR_BYTES) {
            throw new BadRequestException("Avatar image must be 5 MB or smaller");
        }

        String extension = getFileExtension(file.getOriginalFilename());
        String key = "profiles/" + userId + "/avatar" + extension;

        try {
            storageService.uploadStream(key, file.getInputStream(), file.getSize(), file.getContentType());
        } catch (IOException e) {
            throw new StorageException("Failed to read uploaded file", e);
        }

        profile.setAvatarImgKey(key);
        UserProfile savedProfile = userProfileRepository.save(profile);
        return buildProfileResponse(savedProfile, null);
    }

    private ProfileResponse buildProfileResponse(UserProfile profile, CustomUserDetails currentUserDetails) {
        return ProfileResponse.builder()
                .userId(profile.getUserId())
                .publicUserId(profile.getUser().getPublicUserId())
                .email(profile.getUser().getEmail())
                .role(resolvePrimaryRole(profile.getUser()))
                .roles(resolveRoles(profile.getUser()))
                .permissions(resolveEffectivePermissions(profile.getUser()))
                .fullName(profile.getFullName())
                .avatarUrl(getAvatarPresignedUrl(profile.getAvatarImgKey()))
                .headline(profile.getHeadline())
                .bio(profile.getBio())
                .mobileNumber(profile.getMobileNumber())
                .collegeName(profile.getCollegeName())
                .degree(profile.getDegree())
                .branch(profile.getBranch())
                .semesterOrYear(profile.getSemesterOrYear())
                .organization(profile.getOrganization())
                .designation(profile.getDesignation())
                .expertiseArea(profile.getExpertiseArea())
                .dateOfBirth(extendedDataValue(profile, DATE_OF_BIRTH_KEY))
                .gender(extendedDataValue(profile, GENDER_KEY))
                .location(extendedDataValue(profile, LOCATION_KEY))
                .linkedinUrl(extendedDataValue(profile, LINKEDIN_URL_KEY))
                .studentId(extendedDataValue(profile, STUDENT_ID_KEY))
                .graduationYear(extendedDataValue(profile, GRADUATION_YEAR_KEY))
                .experience(extendedDataValue(profile, EXPERIENCE_KEY))
                .extendedData(profile.getExtendedData())
                .impersonationActive(currentUserDetails != null && currentUserDetails.isImpersonating())
                .impersonationActorUserId(currentUserDetails != null && currentUserDetails.isImpersonating()
                        ? currentUserDetails.getActorId() : null)
                .impersonationActorEmail(currentUserDetails != null && currentUserDetails.isImpersonating()
                        ? currentUserDetails.getActorEmail() : null)
                .impersonationActorPermissions(currentUserDetails != null && currentUserDetails.isImpersonating()
                        ? resolveEffectivePermissions(currentUserDetails.getActorUser()) : null)
                .impersonationPurpose(currentUserDetails != null ? currentUserDetails.getImpersonationPurpose() : null)
                .impersonationTargetRole(currentUserDetails != null ? currentUserDetails.getImpersonationTargetRole() : null)
                .impersonationStartedAt(currentUserDetails != null ? currentUserDetails.getImpersonationStartedAt() : null)
                .build();
    }

    private String getAvatarPresignedUrl(String avatarImgKey) {
        if (avatarImgKey == null || avatarImgKey.isEmpty()) {
            return null;
        }
        return storageService.getPresignedUrl(avatarImgKey);
    }

    private String getFileExtension(String filename) {
        if (filename == null || !filename.contains(".")) {
            return ".jpg";
        }
        return filename.substring(filename.lastIndexOf("."));
    }

    private List<String> resolveRoles(User user) {
        Set<String> roles = user.getRoles().stream()
                .map(role -> role.getName())
                .collect(Collectors.toCollection(HashSet::new));
        return roles.stream().sorted().collect(Collectors.toList());
    }

    private List<String> resolveEffectivePermissions(User user) {
        Set<String> permissions = user.getRoles().stream()
                .flatMap(role -> role.getPermissions().stream())
                .map(permission -> permission.getName())
                .collect(Collectors.toCollection(HashSet::new));

        user.getUserPermissions().stream()
                .sorted(Comparator.comparing(userPermission -> userPermission.getPermission().getName()))
                .forEach(userPermission -> {
                    String permissionName = userPermission.getPermission().getName();
                    if (Boolean.TRUE.equals(userPermission.getIsGranted())) {
                        permissions.add(permissionName);
                    } else {
                        permissions.remove(permissionName);
                    }
                });

        return permissions.stream().sorted().collect(Collectors.toList());
    }

    private String resolvePrimaryRole(User user) {
        if (user.getRoles().stream().anyMatch(role ->
                "ADMIN".equals(role.getName()) || "SUPER_ADMIN".equals(role.getName()))) {
            return "admin";
        }
        if (user.getRoles().stream().anyMatch(role -> "INSTRUCTOR".equals(role.getName()))) {
            return "educator";
        }
        return "student";
    }

    private String requireNonBlank(String value, String fieldLabel, int maxLength) {
        if (value == null) {
            return null;
        }

        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new BadRequestException(fieldLabel + " cannot be empty");
        }
        if (trimmed.length() > maxLength) {
            throw new BadRequestException(fieldLabel + " is too long");
        }
        return trimmed;
    }

    private String sanitizeOptional(String value, int maxLength, String fieldLabel) {
        if (value == null) {
            return null;
        }

        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new BadRequestException(fieldLabel + " is too long");
        }
        return trimmed;
    }

    private String normalizeMobileForUpdate(String mobileNumber, UUID userId) {
        if (mobileNumber == null) {
            return null;
        }

        String trimmed = mobileNumber.trim();
        if (trimmed.isEmpty()) {
            return null;
        }

        String normalized = IdentityNormalizationUtil.normalizeIndianMobile(trimmed);
        if (userProfileRepository.existsByMobileNumberAndUserIdNot(normalized, userId)) {
            throw new ConflictException("Mobile number is already associated with another account");
        }
        return normalized;
    }

    private Map<String, Object> mergedExtendedData(
            UserProfile profile,
            Map<String, Object> incomingExtendedData) {

        Map<String, Object> merged = new HashMap<>();
        if (profile.getExtendedData() != null) {
            merged.putAll(profile.getExtendedData());
        }
        if (incomingExtendedData != null) {
            merged.putAll(incomingExtendedData);
        }
        return merged;
    }

    private void applyExtendedField(
            Map<String, Object> extendedData,
            String key,
            String value,
            boolean wasProvided) {

        if (!wasProvided) {
            return;
        }
        if (value == null) {
            extendedData.remove(key);
            return;
        }
        extendedData.put(key, value);
    }

    private String extendedDataValue(UserProfile profile, String key) {
        if (profile.getExtendedData() == null) {
            return null;
        }

        Object value = profile.getExtendedData().get(key);
        return value == null ? null : String.valueOf(value);
    }

    private String normalizeLinkedinUrl(String linkedinUrl) {
        String sanitized = sanitizeOptional(linkedinUrl, 255, "LinkedIn URL");
        if (sanitized == null) {
            return null;
        }

        String normalized = sanitized.startsWith("http://") || sanitized.startsWith("https://")
                ? sanitized
                : "https://" + sanitized;

        if (!normalized.matches("^https?://([a-zA-Z0-9-]+\\.)?linkedin\\.com/.*$")) {
            throw new BadRequestException("LinkedIn URL must point to linkedin.com");
        }
        return normalized;
    }

    private String normalizeDateOfBirth(String dateOfBirth) {
        String sanitized = sanitizeOptional(dateOfBirth, 10, "Date of birth");
        if (sanitized == null) {
            return null;
        }

        try {
            LocalDate parsed = LocalDate.parse(sanitized);
            if (parsed.isAfter(LocalDate.now())) {
                throw new BadRequestException("Date of birth cannot be in the future");
            }
            return parsed.toString();
        } catch (DateTimeParseException ex) {
            throw new BadRequestException("Date of birth must be in YYYY-MM-DD format");
        }
    }

    private String normalizeGraduationYear(String graduationYear) {
        String sanitized = sanitizeOptional(graduationYear, 4, "Graduation year");
        if (sanitized == null) {
            return null;
        }

        try {
            int year = Integer.parseInt(sanitized);
            if (year < 1900 || year > 2100) {
                throw new BadRequestException("Graduation year must be between 1900 and 2100");
            }
            return String.valueOf(year);
        } catch (NumberFormatException ex) {
            throw new BadRequestException("Graduation year must be a valid 4-digit year");
        }
    }
}
