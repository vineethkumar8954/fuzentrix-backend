package com.fuzentrix.backend.service.signup;

import com.fuzentrix.backend.dto.auth.CompleteSignupRequest;
import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.repository.RoleRepository;
import com.fuzentrix.backend.repository.UserProfileRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.service.PublicUserIdService;
import com.fuzentrix.backend.service.UserProfileService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignupRegistrationServiceTest {

    @Mock
    private SignupOtpService signupOtpService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserProfileRepository userProfileRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private UserProfileService userProfileService;

    @Mock
    private PublicUserIdService publicUserIdService;

    @Mock
    private SignupRegistrationHelper signupRegistrationHelper;

    @InjectMocks
    private SignupRegistrationService signupRegistrationService;

    @Test
    void completeSignupCreatesStudentUserAndProfile() {
        CompleteSignupRequest request = new CompleteSignupRequest(
                "token-123",
                "Jane Doe",
                "SecurePass1!",
                "Example College",
                "B.Tech",
                "CSE",
                "3rd Year",
                null,
                null,
                null,
                Map.of("profileMode", "student")
        );
        VerifiedSignupState verifiedSignupState = new VerifiedSignupState(
                "student@example.com",
                "+919876543210",
                OffsetDateTime.now()
        );
        Role studentRole = new Role();
        studentRole.setName("STUDENT");

        when(signupOtpService.getVerifiedSignup("token-123")).thenReturn(verifiedSignupState);
        when(userRepository.existsByEmailIgnoreCase("student@example.com")).thenReturn(false);
        when(userProfileRepository.existsByMobileNumber("+919876543210")).thenReturn(false);
        when(roleRepository.findByName("STUDENT")).thenReturn(Optional.of(studentRole));
        when(passwordEncoder.encode("SecurePass1!")).thenReturn("encoded-password");
        when(publicUserIdService.generateUniquePublicUserId(any(OffsetDateTime.class))).thenReturn("FZ2606AP24");

        signupRegistrationService.completeSignup(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(signupRegistrationHelper).registerUserWithProfile(userCaptor.capture(), eq(request), eq("+919876543210"));
        assertEquals("student@example.com", userCaptor.getValue().getEmail());
        assertEquals("encoded-password", userCaptor.getValue().getPasswordHash());
        assertEquals("FZ2606AP24", userCaptor.getValue().getPublicUserId());
        verify(signupOtpService).deleteVerifiedSignup("token-123");
    }

    @Test
    void completeSignupRejectsExistingMobile() {
        CompleteSignupRequest request = new CompleteSignupRequest(
                "token-123",
                "Jane Doe",
                "SecurePass1!",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
        VerifiedSignupState verifiedSignupState = new VerifiedSignupState(
                "student@example.com",
                "+919876543210",
                OffsetDateTime.now()
        );

        when(signupOtpService.getVerifiedSignup("token-123")).thenReturn(verifiedSignupState);
        when(userRepository.existsByEmailIgnoreCase("student@example.com")).thenReturn(false);
        when(userProfileRepository.existsByMobileNumber("+919876543210")).thenReturn(true);

        assertThrows(ConflictException.class, () -> signupRegistrationService.completeSignup(request));
        verify(signupRegistrationHelper, never()).registerUserWithProfile(any(), any(), any());
        verify(signupOtpService, never()).deleteVerifiedSignup(any());
    }
}
