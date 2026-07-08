package com.fuzentrix.backend.service.mail;

public interface OtpMailService {

    void sendSignupOtpEmail(String email, String otp, long expirySeconds);

    void sendPasswordResetOtpEmail(String email, String otp, long expirySeconds);

    void sendAdminLoginOtpEmail(String email, String otp, long expirySeconds);

    void sendWelcomeEmail(String email, String fullName, String tempPassword);
}
