package com.fuzentrix.backend.service;

import com.fuzentrix.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
class PublicUserIdServiceTest {

    @Mock
    private UserRepository userRepository;

    @Test
    void generateUsesRegistrationYearAndMonth() {
        PublicUserIdService service = new PublicUserIdService(userRepository);

        String publicUserId = service.generate(OffsetDateTime.parse("2027-01-15T10:15:30+05:30"));

        assertTrue(publicUserId.startsWith("FZ2701"));
        assertEquals(10, publicUserId.length());
        assertTrue(publicUserId.substring(6).matches("[A-Z0-9]{4}"));
    }

    @Test
    void generateChangesPrefixForDifferentRegistrationMonth() {
        PublicUserIdService service = new PublicUserIdService(userRepository);

        String publicUserId = service.generate(OffsetDateTime.parse("2031-12-02T10:15:30+05:30"));

        assertTrue(publicUserId.startsWith("FZ3112"));
        assertFalse(publicUserId.startsWith("FZ2701"));
    }
}
