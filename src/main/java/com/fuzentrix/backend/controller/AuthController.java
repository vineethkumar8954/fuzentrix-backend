package com.fuzentrix.backend.controller;

import com.fuzentrix.backend.dto.auth.CompleteSignupRequest;
import com.fuzentrix.backend.dto.auth.LoginRequest;
import com.fuzentrix.backend.dto.auth.LoginResendOtpRequest;
import com.fuzentrix.backend.dto.auth.LoginResponse;
import com.fuzentrix.backend.dto.auth.LoginVerifyOtpRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetCompleteRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetRequestOtpRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetRequestOtpResponse;
import com.fuzentrix.backend.dto.auth.PasswordResetVerifyOtpRequest;
import com.fuzentrix.backend.dto.auth.PasswordResetVerifyOtpResponse;
import com.fuzentrix.backend.dto.auth.RegisterRequest;
import com.fuzentrix.backend.dto.auth.RequestOtpResponse;
import com.fuzentrix.backend.dto.auth.SignupOtpRequest;
import com.fuzentrix.backend.dto.auth.VerifyOtpRequest;
import com.fuzentrix.backend.dto.auth.VerifyOtpResponse;
import com.fuzentrix.backend.dto.common.ApiResult;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.fuzentrix.backend.service.passwordreset.PasswordResetService;
import com.fuzentrix.backend.service.signup.SignupOtpService;
import com.fuzentrix.backend.service.signup.SignupRegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Login, OTP-based signup, password reset, token refresh, and logout")
public class AuthController {

    @Value("${app.security.trusted-proxies:127.0.0.1/32,::1/128}")
    private String trustedProxies;

    private final AuthService authService;
    private final SignupOtpService signupOtpService;
    private final SignupRegistrationService signupRegistrationService;
    private final PasswordResetService passwordResetService;

    @Operation(summary = "Login", description = "Authenticates with email/password. Sets HttpOnly JWT cookies on success. Admins with 2FA enabled receive twoFactorRequired=true instead of cookies — complete via /login/verify-otp.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Login successful — JWT cookies set, or twoFactorRequired=true if 2FA is needed"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "401", description = "Invalid credentials")
    })
    @PostMapping("/login")
    public ResponseEntity<ApiResult<LoginResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        LoginResponse response = authService.login(request, httpRequest, httpResponse);
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @Operation(summary = "Verify login OTP", description = "Completes 2FA login by verifying the OTP sent to the admin's email. Sets JWT cookies on success.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "OTP verified — JWT cookies set"),
        @ApiResponse(responseCode = "400", description = "Invalid or expired OTP")
    })
    @PostMapping("/login/verify-otp")
    public ResponseEntity<ApiResult<Void>> verifyLoginOtp(
            @Valid @RequestBody LoginVerifyOtpRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        authService.verifyLoginOtp(request, httpRequest, httpResponse);
        return ResponseEntity.ok(ApiResult.ok(null));
    }

    @Operation(summary = "Resend login OTP", description = "Resends the 2FA OTP for an in-progress admin login. Subject to rate limiting and cooldown.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "OTP resent — new pendingToken returned"),
        @ApiResponse(responseCode = "400", description = "Invalid pending token, cooldown active, or max attempts exceeded")
    })
    @PostMapping("/login/resend-otp")
    public ResponseEntity<ApiResult<LoginResponse>> resendLoginOtp(
            @Valid @RequestBody LoginResendOtpRequest request
    ) {
        LoginResponse response = authService.resendLoginOtp(request);
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @Operation(summary = "Register (disabled)", description = "Direct registration is disabled. Use the OTP signup flow instead.")
    @ApiResponse(responseCode = "400", description = "Direct registration is disabled")
    @PostMapping("/register")
    public ResponseEntity<Void> register(
            @Valid @RequestBody RegisterRequest request
    ) {
        throw new BadRequestException("Direct registration is disabled. Use the OTP signup flow.");
    }

    @Operation(summary = "Request signup OTP", description = "Sends a one-time code to the provided email to begin the signup flow.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "OTP sent"),
        @ApiResponse(responseCode = "400", description = "Invalid email or rate limit exceeded")
    })
    @PostMapping("/signup/request-otp")
    public ResponseEntity<ApiResult<RequestOtpResponse>> requestOtp(
            @Valid @RequestBody SignupOtpRequest request,
            HttpServletRequest httpRequest
    ) {
        RequestOtpResponse response = signupOtpService.requestOtp(request, resolveClientIp(httpRequest));
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @Operation(summary = "Verify signup OTP", description = "Validates the OTP and returns a short-lived signup token to complete registration.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "OTP verified — signup token returned"),
        @ApiResponse(responseCode = "400", description = "Invalid or expired OTP")
    })
    @PostMapping("/signup/verify-otp")
    public ResponseEntity<ApiResult<VerifyOtpResponse>> verifyOtp(
            @Valid @RequestBody VerifyOtpRequest request
    ) {
        VerifyOtpResponse response = signupOtpService.verifyOtp(request);
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @Operation(summary = "Complete signup", description = "Creates the user account using the signup token from the verify-otp step.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Account created"),
        @ApiResponse(responseCode = "400", description = "Invalid signup token or validation error")
    })
    @PostMapping("/signup/complete")
    public ResponseEntity<ApiResult<Void>> completeSignup(
            @Valid @RequestBody CompleteSignupRequest request
    ) {
        signupRegistrationService.completeSignup(request);
        return ResponseEntity.status(201).body(ApiResult.created(null));
    }

    @Operation(summary = "Request password reset OTP", description = "Sends a reset OTP to the email. Response is intentionally generic to avoid user enumeration.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Response sent (OTP delivered if account exists)"),
        @ApiResponse(responseCode = "400", description = "Validation error or rate limit exceeded")
    })
    @PostMapping("/password-reset/request-otp")
    public ResponseEntity<ApiResult<PasswordResetRequestOtpResponse>> requestPasswordResetOtp(
            @Valid @RequestBody PasswordResetRequestOtpRequest request,
            HttpServletRequest httpRequest
    ) {
        PasswordResetRequestOtpResponse response = passwordResetService.requestOtp(request, resolveClientIp(httpRequest));
        return ResponseEntity.ok(
                ApiResult.<PasswordResetRequestOtpResponse>builder()
                        .success(true)
                        .statusCode(200)
                        .message(passwordResetService.getGenericRequestMessage())
                        .data(response)
                        .build()
        );
    }

    @Operation(summary = "Verify password reset OTP", description = "Validates the reset OTP and returns a short-lived reset token.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "OTP verified — reset token returned"),
        @ApiResponse(responseCode = "400", description = "Invalid or expired OTP")
    })
    @PostMapping("/password-reset/verify-otp")
    public ResponseEntity<ApiResult<PasswordResetVerifyOtpResponse>> verifyPasswordResetOtp(
            @Valid @RequestBody PasswordResetVerifyOtpRequest request
    ) {
        PasswordResetVerifyOtpResponse response = passwordResetService.verifyOtp(request);
        return ResponseEntity.ok(ApiResult.ok(response));
    }

    @Operation(summary = "Complete password reset", description = "Sets a new password using the reset token from the verify-otp step.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Password updated"),
        @ApiResponse(responseCode = "400", description = "Invalid reset token or weak password")
    })
    @PostMapping("/password-reset/complete")
    public ResponseEntity<ApiResult<Void>> completePasswordReset(
            @Valid @RequestBody PasswordResetCompleteRequest request
    ) {
        passwordResetService.completeReset(request);
        return ResponseEntity.ok(ApiResult.ok(null));
    }

    @Operation(summary = "Refresh access token", description = "Issues a new access token using the refresh token cookie.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "New access token set in cookie"),
        @ApiResponse(responseCode = "401", description = "Refresh token missing, invalid, or expired")
    })
    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        authService.refreshToken(request, response);
        return ResponseEntity.ok().build();
    }

    @Operation(summary = "Logout", description = "Invalidates the current session and clears JWT cookies.")
    @ApiResponse(responseCode = "200", description = "Logged out successfully")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        authService.logout(request, response);
        return ResponseEntity.ok().build();
    }

    private String resolveClientIp(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        if (!isTrustedProxy(remoteAddr)) {
            return remoteAddr;
        }

        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            for (String part : forwardedFor.split(",")) {
                String candidate = part.trim();
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        return remoteAddr;
    }

    private boolean isTrustedProxy(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return false;
        }

        for (String proxy : trustedProxies.split(",")) {
            String trimmedProxy = proxy.trim();
            if (!trimmedProxy.isEmpty() && new IpAddressMatcher(trimmedProxy).matches(remoteAddr)) {
                return true;
            }
        }

        return false;
    }
}
