package com.fuzentrix.backend.service;

import com.fuzentrix.backend.dto.ProfileDto;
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
    public void createProfile(User user, String fullName) {
        UserProfile profile = UserProfile.builder()
                .user(user)
                .fullName(fullName)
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
