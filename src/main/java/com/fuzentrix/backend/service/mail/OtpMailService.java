package com.fuzentrix.backend.service.mail;

public interface OtpMailService {

    void sendSignupOtpEmail(String email, String otp, long expirySeconds);

    void sendPasswordResetOtpEmail(String email, String otp, long expirySeconds);
}
