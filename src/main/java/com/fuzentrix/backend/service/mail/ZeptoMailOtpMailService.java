package com.fuzentrix.backend.service.mail;

import com.fuzentrix.backend.util.LogMaskingUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.PostConstruct;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "zeptomail")
@Slf4j
public class ZeptoMailOtpMailService implements OtpMailService {

    private final RestClient.Builder restClientBuilder;
    private final AppMailProperties mailProperties;
    private RestClient restClient;

    @PostConstruct
    void init() {
        this.restClient = restClientBuilder
                .baseUrl(mailProperties.getZepto().getUrl())
                .build();
    }

    @Override
    @Retryable(retryFor = MailDeliveryException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendSignupOtpEmail(String email, String otp, long expirySeconds) {
        String escapedOtp = escapeHtml(otp);
        sendOtpEmail(
                email,
                "Verify your Fuzentrix account",
                "Your Fuzentrix verification code is " + otp + ". It expires in " + Math.max(1, expirySeconds / 60) + " minutes.",
                """
                        <div style="font-family:Arial,sans-serif;line-height:1.6;color:#111827">
                          <p>Your Fuzentrix verification code is:</p>
                          <p style="font-size:24px;font-weight:700;letter-spacing:4px;">%s</p>
                          <p>This code expires in %d minutes.</p>
                          <p>If you did not request this code, you can ignore this email.</p>
                        </div>
                        """.formatted(escapedOtp, Math.max(1, expirySeconds / 60))
        );
    }

    @Override
    @Retryable(retryFor = MailDeliveryException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendPasswordResetOtpEmail(String email, String otp, long expirySeconds) {
        String escapedOtp = escapeHtml(otp);
        sendOtpEmail(
                email,
                "Reset your Fuzentrix password",
                "Your Fuzentrix password reset code is " + otp + ". It expires in " + Math.max(1, expirySeconds / 60) + " minutes.",
                """
                        <div style="font-family:Arial,sans-serif;line-height:1.6;color:#111827">
                          <p>Your Fuzentrix password reset code is:</p>
                          <p style="font-size:24px;font-weight:700;letter-spacing:4px;">%s</p>
                          <p>This code expires in %d minutes.</p>
                          <p>If you did not request a password reset, you can ignore this email.</p>
                        </div>
                        """.formatted(escapedOtp, Math.max(1, expirySeconds / 60))
        );
    }

    @Override
    @Retryable(retryFor = MailDeliveryException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendAdminLoginOtpEmail(String email, String otp, long expirySeconds) {
        String escapedOtp = escapeHtml(otp);
        sendOtpEmail(
                email,
                "Verify your Fuzentrix admin login",
                "Your Fuzentrix admin login verification code is " + otp + ". It expires in " + Math.max(1, expirySeconds / 60) + " minutes.",
                """
                        <div style="font-family:Arial,sans-serif;line-height:1.6;color:#111827">
                          <p>Your Fuzentrix admin login verification code is:</p>
                          <p style="font-size:24px;font-weight:700;letter-spacing:4px;">%s</p>
                          <p>This code expires in %d minutes.</p>
                          <p>If you did not attempt to sign in, please reset your password immediately.</p>
                        </div>
                        """.formatted(escapedOtp, Math.max(1, expirySeconds / 60))
        );
    }

    @Override
    @Retryable(retryFor = MailDeliveryException.class, maxAttempts = 3, backoff = @Backoff(delay = 1000, multiplier = 2))
    public void sendWelcomeEmail(String email, String fullName, String tempPassword) {
        String escapedName = escapeHtml(fullName);
        String escapedPassword = escapeHtml(tempPassword);
        sendOtpEmail(
                email,
                "Welcome to Fuzentrix",
                "Hi " + fullName + ", your Fuzentrix account has been created. Your temporary password is: " + tempPassword + ". Please log in and change your password immediately.",
                """
                        <div style="font-family:Arial,sans-serif;line-height:1.6;color:#111827">
                          <p>Hi %s,</p>
                          <p>Your Fuzentrix account has been created. Your temporary password is:</p>
                          <p style="font-size:24px;font-weight:700;letter-spacing:4px;">%s</p>
                          <p>Please log in and change your password immediately.</p>
                        </div>
                        """.formatted(escapedName, escapedPassword)
        );
    }

    private void sendOtpEmail(String email, String subject, String textBody, String htmlBody) {
        AppMailProperties.Zepto zepto = mailProperties.getZepto();

        Map<String, Object> payload = Map.of(
                "from", Map.of("address", mailProperties.getFrom()),
                "to", List.of(Map.of(
                        "email_address", Map.of("address", email)
                )),
                "subject", subject,
                "textbody", textBody,
                "htmlbody", htmlBody
        );

        try {
            restClient.post()
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", zepto.getToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, response) -> {
                        String responseBody = readBody(response);
                        throw new MailDeliveryException(
                                "ZeptoMail API returned " + response.getStatusCode().value() + " for " + LogMaskingUtil.maskEmail(email)
                                        + (responseBody.isBlank() ? "" : " body=" + responseBody)
                        );
                    })
                    .toBodilessEntity();

            log.info("ZeptoMail email delivered to {}", LogMaskingUtil.maskEmail(email));
        } catch (MailDeliveryException ex) {
            log.warn("ZeptoMail email delivery failed for {}", LogMaskingUtil.maskEmail(email), ex);
            throw ex;
        } catch (RestClientException ex) {
            log.warn("ZeptoMail request failed for {}", LogMaskingUtil.maskEmail(email), ex);
            throw new MailDeliveryException("ZeptoMail request failed", ex);
        }
    }

    private String readBody(org.springframework.http.client.ClientHttpResponse response) {
        try {
            return new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "";
        }
    }

    private String escapeHtml(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value, StandardCharsets.UTF_8.name());
    }
}
