package com.fuzentrix.backend.service.media;

import com.fuzentrix.backend.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
@Slf4j
public class StreamTokenService {

    @Value("${cdn.token-secret}")
    private String tokenSecret;

    @Value("${cdn.token-ttl-seconds:14400}")
    private long tokenTtlSeconds;

    /**
     * Generates an HMAC-SHA256 signed token scoped to hls/{assetId}/.
     * Token: hex(HMAC-SHA256(secret, assetId + ":" + expiry))
     */
    public StreamToken generate(UUID assetId) {
        long expiry = Instant.now().getEpochSecond() + tokenTtlSeconds;
        String message = assetId + ":" + expiry;
        String token = hmac(message);
        return new StreamToken(token, expiry);
    }

    /**
     * Validates a token. Returns true if signature is correct and not expired.
     * Used internally — the Cloudflare Worker independently validates in production.
     */
    public boolean validate(UUID assetId, String token, long expiry) {
        if (Instant.now().getEpochSecond() > expiry) return false;
        String expected = hmac(assetId + ":" + expiry);
        return expected.equals(token);
    }

    private String hmac(String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(tokenSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] bytes = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (Exception e) {
            throw new BadRequestException("Token generation failed: " + e.getMessage());
        }
    }

    public record StreamToken(String token, long expiry) {}
}
