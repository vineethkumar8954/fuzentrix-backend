package com.fuzentrix.backend.service.mail;

import com.fuzentrix.backend.util.LogMaskingUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "smtp", matchIfMissing = true)
@Slf4j
public class SmtpOtpMailService implements OtpMailService {

    private final JavaMailSender mailSender;
    private final AppMailProperties mailProperties;

    @Override
    @Retryable(retryFor = MailDeliveryException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendSignupOtpEmail(String email, String otp, long expirySeconds) {
        sendTextMail(
                email,
                "Verify your Fuzentrix account",
                """
                        Your Fuzentrix verification code is %s.

                        This code expires in %d minutes.

                        If you did not request this code, you can ignore this email.
                        """.formatted(otp, Math.max(1, expirySeconds / 60))
        );
    }

    @Override
    @Retryable(retryFor = MailDeliveryException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendPasswordResetOtpEmail(String email, String otp, long expirySeconds) {
        sendTextMail(
                email,
                "Reset your Fuzentrix password",
                """
                        Your Fuzentrix password reset code is %s.

                        This code expires in %d minutes.

                        If you did not request a password reset, you can ignore this email.
                        """.formatted(otp, Math.max(1, expirySeconds / 60))
        );
    }

    @Override
    @Retryable(retryFor = MailDeliveryException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendAdminLoginOtpEmail(String email, String otp, long expirySeconds) {
        sendTextMail(
                email,
                "Verify your Fuzentrix admin login",
                """
                        Your Fuzentrix admin login verification code is %s.

                        This code expires in %d minutes.

                        If you did not attempt to sign in, please reset your password immediately.
                        """.formatted(otp, Math.max(1, expirySeconds / 60))
        );
    }

    @Override
    @Retryable(retryFor = MailDeliveryException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendWelcomeEmail(String email, String fullName, String tempPassword) {
        sendTextMail(
                email,
                "Welcome to Fuzentrix",
                """
                        Hi %s,

                        Your Fuzentrix account has been created.
                        Your temporary password is: %s

                        Please log in and change your password immediately.
                        """.formatted(fullName, tempPassword)
        );
    }

    private void sendTextMail(String email, String subject, String textBody) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(email);
            message.setFrom(mailProperties.getFrom());
            message.setReplyTo(mailProperties.getReplyTo());
            message.setSubject(subject);
            message.setText(textBody);
            mailSender.send(message);
            log.info("SMTP email delivered to {}", LogMaskingUtil.maskEmail(email));
        } catch (MailException ex) {
            log.warn("SMTP email delivery failed for {}", LogMaskingUtil.maskEmail(email), ex);
            throw new MailDeliveryException("SMTP email delivery failed", ex);
        }
    }
}
