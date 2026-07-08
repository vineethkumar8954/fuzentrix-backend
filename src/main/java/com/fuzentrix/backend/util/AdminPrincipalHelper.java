package com.fuzentrix.backend.util;

import com.fuzentrix.backend.security.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class AdminPrincipalHelper {

    public UUID getActorId(Authentication authentication) {
        return ((CustomUserDetails) authentication.getPrincipal()).getActorId();
    }

    public boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
            .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    public boolean isSuperAdmin(Authentication authentication) {
        return hasRole(authentication, "SUPER_ADMIN");
    }

    public String getIpAddress(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
