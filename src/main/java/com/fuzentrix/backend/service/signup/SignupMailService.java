package com.fuzentrix.backend.service.signup;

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
public class SignupMailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from}")
    private String fromAddress;

    @Value("${app.mail.reply-to}")
    private String replyToAddress;

    @Retryable(retryFor = MailException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendOtpEmail(String email, String otp, long expirySeconds) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(email);
        message.setFrom(fromAddress);
        message.setReplyTo(replyToAddress);
        message.setSubject("Verify your Fuzentrix account");
        message.setText("""
                Your Fuzentrix verification code is %s.

                This code expires in %d minutes.

                If you did not request this code, you can ignore this email.
                """.formatted(otp, Math.max(1, expirySeconds / 60)));
        mailSender.send(message);
    }
}
