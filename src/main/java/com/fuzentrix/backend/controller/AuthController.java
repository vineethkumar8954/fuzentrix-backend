package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.dto.auth.CompleteSignupRequest;
import com.fuzentrix.backend.dto.auth.LoginRequest;
import com.fuzentrix.backend.dto.auth.RegisterRequest;
import com.fuzentrix.backend.dto.auth.RequestOtpResponse;
import com.fuzentrix.backend.dto.auth.SignupOtpRequest;
import com.fuzentrix.backend.dto.auth.VerifyOtpRequest;
import com.fuzentrix.backend.dto.auth.VerifyOtpResponse;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.service.AuthService;
import com.fuzentrix.backend.service.signup.SignupOtpService;
import com.fuzentrix.backend.service.signup.SignupRegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final SignupOtpService signupOtpService;
    private final SignupRegistrationService signupRegistrationService;

    @PostMapping("/login")
    public ResponseEntity<Void> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        authService.login(request, httpRequest, httpResponse);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/register")
    public ResponseEntity<Void> register(
            @Valid @RequestBody RegisterRequest request
    ) {
        throw new BadRequestException("Direct registration is disabled. Use the OTP signup flow.");
    }

    @PostMapping("/signup/request-otp")
    public ResponseEntity<ApiResult<RequestOtpResponse>> requestOtp(
            @Valid @RequestBody SignupOtpRequest request,
            HttpServletRequest httpRequest
    ) {
        RequestOtpResponse response = signupOtpService.requestOtp(request, resolveClientIp(httpRequest));
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @PostMapping("/signup/verify-otp")
    public ResponseEntity<ApiResult<VerifyOtpResponse>> verifyOtp(
            @Valid @RequestBody VerifyOtpRequest request
    ) {
        VerifyOtpResponse response = signupOtpService.verifyOtp(request);
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @PostMapping("/signup/complete")
    public ResponseEntity<ApiResult<Void>> completeSignup(
            @Valid @RequestBody CompleteSignupRequest request
    ) {
        signupRegistrationService.completeSignup(request);
        return ResponseEntity.status(201).body(ApiResult.created(null));
    }

    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        authService.refreshToken(request, response);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        authService.logout(request, response);
        return ResponseEntity.ok().build();
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
