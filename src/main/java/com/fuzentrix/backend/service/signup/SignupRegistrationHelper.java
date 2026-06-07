package com.fuzentrix.backend.service.signup;

import com.fuzentrix.backend.dto.auth.CompleteSignupRequest;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.service.UserProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class SignupRegistrationHelper {

    private final UserRepository userRepository;
    private final UserProfileService userProfileService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registerUserWithProfile(User user, CompleteSignupRequest request, String mobileNumber) {
        userRepository.saveAndFlush(user);
        userProfileService.createProfile(user, request, mobileNumber);
    }
}
