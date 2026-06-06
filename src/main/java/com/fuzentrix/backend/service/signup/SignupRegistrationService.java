package com.fuzentrix.backend.service.signup;

import com.fuzentrix.backend.dto.auth.CompleteSignupRequest;
import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.exception.UnauthorizedException;
import com.fuzentrix.backend.repository.RoleRepository;
import com.fuzentrix.backend.repository.UserProfileRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.service.PublicUserIdService;
import com.fuzentrix.backend.service.UserProfileService;
import com.fuzentrix.backend.util.LogMaskingUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class SignupRegistrationService {

    private static final int MAX_PUBLIC_USER_ID_COLLISION_RETRY = 3;

    private final SignupOtpService signupOtpService;
    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserProfileService userProfileService;
    private final PublicUserIdService publicUserIdService;
    private final SignupRegistrationHelper signupRegistrationHelper;

    public void completeSignup(CompleteSignupRequest request) {
        String verificationToken = request.getVerificationToken().trim();
        VerifiedSignupState verifiedSignupState = signupOtpService.getVerifiedSignup(verificationToken);

        if (userRepository.existsByEmailIgnoreCase(verifiedSignupState.email())) {
            throw new ConflictException("Email is already registered");
        }
        if (userProfileRepository.existsByMobileNumber(verifiedSignupState.mobileNumber())) {
            throw new ConflictException("Mobile number is already registered");
        }

        Role studentRole = roleRepository.findByName("STUDENT")
                .orElseThrow(() -> new UnauthorizedException("Default STUDENT role not found"));

        OffsetDateTime registeredAt = OffsetDateTime.now();
        User user = User.builder()
                .email(verifiedSignupState.email())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .publicUserId(publicUserIdService.generateUniquePublicUserId(registeredAt))
                .isActive(true)
                .build();
        user.getRoles().add(studentRole);

        int retryCount = 0;
        while (true) {
            try {
                signupRegistrationHelper.registerUserWithProfile(user, request, verifiedSignupState.mobileNumber());
                break;
            } catch (DataIntegrityViolationException ex) {
                if (isPublicUserIdCollision(ex) && retryCount < MAX_PUBLIC_USER_ID_COLLISION_RETRY) {
                    retryCount++;
                    user.setPublicUserId(publicUserIdService.generateUniquePublicUserId(registeredAt));
                    continue;
                }
                throw new ConflictException("Email or mobile number is already registered", ex);
            }
        }

        signupOtpService.deleteVerifiedSignup(verificationToken);
        log.info(
                "Signup completed email={} mobile={}",
                LogMaskingUtil.maskEmail(verifiedSignupState.email()),
                LogMaskingUtil.maskMobile(verifiedSignupState.mobileNumber())
        );
    }

    private boolean isPublicUserIdCollision(DataIntegrityViolationException ex) {
        String message = ex.getMostSpecificCause() != null
                ? ex.getMostSpecificCause().getMessage()
                : null;
        return message != null && message.toLowerCase(Locale.ROOT).contains("public_user_id");
    }
}
