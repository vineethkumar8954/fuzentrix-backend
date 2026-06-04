package com.fuzentrix.backend.service;

import com.fuzentrix.backend.exception.ServiceUnavailableException;
import com.fuzentrix.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.OffsetDateTime;

@Service
@RequiredArgsConstructor
public class PublicUserIdService {

    private static final String PREFIX = "FZ";
    private static final String RANDOM_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int RANDOM_SUFFIX_LENGTH = 4;
    private static final int MAX_GENERATION_ATTEMPTS = 10;

    private final UserRepository userRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public String generateUniquePublicUserId(OffsetDateTime registeredAt) {
        for (int attempt = 0; attempt < MAX_GENERATION_ATTEMPTS; attempt++) {
            String candidate = generate(registeredAt);
            if (!userRepository.existsByPublicUserId(candidate)) {
                return candidate;
            }
        }

        throw new ServiceUnavailableException("Unable to generate user ID. Please try again.");
    }

    String generate(OffsetDateTime registeredAt) {
        String year = String.format("%02d", registeredAt.getYear() % 100);
        String month = String.format("%02d", registeredAt.getMonthValue());
        return PREFIX + year + month + randomSuffix();
    }

    private String randomSuffix() {
        StringBuilder suffix = new StringBuilder(RANDOM_SUFFIX_LENGTH);
        for (int i = 0; i < RANDOM_SUFFIX_LENGTH; i++) {
            suffix.append(RANDOM_CHARS.charAt(secureRandom.nextInt(RANDOM_CHARS.length())));
        }
        return suffix.toString();
    }
}
