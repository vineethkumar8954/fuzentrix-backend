package com.fuzentrix.backend.service;

import com.fuzentrix.backend.dto.ProfileDto;
import com.fuzentrix.backend.dto.auth.CompleteSignupRequest;
import com.fuzentrix.backend.dto.auth.RegisterRequest;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserProfile;
import com.fuzentrix.backend.exception.NotFoundException;
import com.fuzentrix.backend.exception.StorageException;
import com.fuzentrix.backend.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserProfileService {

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
    public ProfileDto.ProfileResponse getProfile(UUID userId) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Profile not found"));

        return ProfileDto.ProfileResponse.builder()
                .userId(profile.getUserId())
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
                .extendedData(profile.getExtendedData())
                .build();
    }

    @Transactional(readOnly = true)
    public ProfileDto.PublicProfileResponse getPublicProfile(UUID userId) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Profile not found"));

        return ProfileDto.PublicProfileResponse.builder()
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
    public void updateProfile(UUID userId, ProfileDto.UpdateProfileRequest request) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Profile not found"));

        if (request.getFullName() != null) profile.setFullName(request.getFullName());
        if (request.getHeadline() != null) profile.setHeadline(request.getHeadline());
        if (request.getBio() != null) profile.setBio(request.getBio());
        if (request.getMobileNumber() != null) profile.setMobileNumber(request.getMobileNumber());
        if (request.getCollegeName() != null) profile.setCollegeName(request.getCollegeName());
        if (request.getDegree() != null) profile.setDegree(request.getDegree());
        if (request.getBranch() != null) profile.setBranch(request.getBranch());
        if (request.getSemesterOrYear() != null) profile.setSemesterOrYear(request.getSemesterOrYear());
        if (request.getOrganization() != null) profile.setOrganization(request.getOrganization());
        if (request.getDesignation() != null) profile.setDesignation(request.getDesignation());
        if (request.getExpertiseArea() != null) profile.setExpertiseArea(request.getExpertiseArea());
        if (request.getExtendedData() != null) profile.setExtendedData(request.getExtendedData());

        userProfileRepository.save(profile);
    }

    @Transactional
    public void updateAvatar(UUID userId, MultipartFile file) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Profile not found"));

        if (file.getContentType() == null || !file.getContentType().startsWith("image/")) {
            throw new IllegalArgumentException("Only image files are allowed");
        }

        String extension = getFileExtension(file.getOriginalFilename());
        String key = "profiles/" + userId + "/avatar" + extension;

        try {
            storageService.uploadStream(key, file.getInputStream(), file.getSize(), file.getContentType());
        } catch (IOException e) {
            throw new StorageException("Failed to read uploaded file", e);
        }

        profile.setAvatarImgKey(key);
        userProfileRepository.save(profile);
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
}
