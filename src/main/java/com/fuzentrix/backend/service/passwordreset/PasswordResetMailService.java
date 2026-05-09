package com.fuzentrix.backend.service.passwordreset;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PasswordResetMailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from}")
    private String fromAddress;

    @Value("${app.mail.reply-to}")
    private String replyToAddress;

    @Retryable(retryFor = MailException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendPasswordResetOtpEmail(String email, String otp, long expirySeconds) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(email);
        message.setFrom(fromAddress);
        message.setReplyTo(replyToAddress);
        message.setSubject("Reset your Fuzentrix password");
        message.setText("""
                Your Fuzentrix password reset code is %s.

                This code expires in %d minutes.

                If you did not request a password reset, you can ignore this email.
                """.formatted(otp, Math.max(1, expirySeconds / 60)));
        mailSender.send(message);
    }
}
