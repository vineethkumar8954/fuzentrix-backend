package com.fuzentrix.backend.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.fuzentrix.backend.service.RedisSessionService;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;
    private final RedisSessionService redisSessionService;

    public static final String ACCESS_TOKEN_COOKIE_NAME = "access_token";
    public static final String USER_VIEW_COOKIE_NAME = "super_admin_view_token";

    @Value("${app.jwt.expiration}")
    private long jwtExpiration;

    @Value("${app.security.cookie.secure:false}")
    private boolean cookieSecure;

    @Value("${app.session.renewal-threshold-ms:900000}")
    private long renewalThresholdMs;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        
        final String jwt = extractJwtFromCookie(request);
        
        if (jwt == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        if (path.startsWith("/api/v1/auth/") || path.startsWith("/api/v1/health/") || path.startsWith("/swagger-ui/") || path.startsWith("/v3/api-docs")) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            final String userEmail = jwtService.extractUsername(jwt);
            if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                CustomUserDetails actorDetails = (CustomUserDetails) this.userDetailsService.loadUserByUsername(userEmail);
                
                if (jwtService.isTokenValid(jwt, actorDetails)) {
                    boolean isStudent = actorDetails.getAuthorities().stream()
                            .anyMatch(a -> a.getAuthority().equals("STUDENT") || a.getAuthority().equals("ROLE_STUDENT"));
                    
                    if (isStudent) {
                        String userId = jwtService.extractClaim(jwt, claims -> claims.get("userId", String.class));
                        String sessionId = jwtService.extractSessionId(jwt);
                        
                        if (userId != null && sessionId != null) {
                            String activeSessionId = redisSessionService.getActiveSession(userId);
                            if (activeSessionId == null || !activeSessionId.equals(sessionId)) {
                                writeSessionReplacedError(response);
                                return;
                            }
                        }
                    }

                    UserDetails authenticatedDetails = resolveEffectiveUserDetails(request, actorDetails);

                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            authenticatedDetails,
                            null,
                            authenticatedDetails.getAuthorities()
                    );
                    authToken.setDetails(
                            new WebAuthenticationDetailsSource().buildDetails(request)
                    );
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                    maybeRenewAccessToken(jwt, actorDetails, response);
                }
            }
        } catch (JwtException e) {
            // Token is invalid or expired
            logger.warn("Invalid JWT token: " + e.getMessage());
        }

        filterChain.doFilter(request, response);
    }

    private void maybeRenewAccessToken(String jwt, UserDetails userDetails, HttpServletResponse response) {
        try {
            long msUntilExpiry = jwtService.extractExpiration(jwt).getTime() - System.currentTimeMillis();
            if (renewalThresholdMs <= 0 || msUntilExpiry <= 0 || msUntilExpiry >= renewalThresholdMs) {
                return;
            }

            Map<String, Object> claims = new HashMap<>();
            String sessionId = jwtService.extractSessionId(jwt);
            if (sessionId != null) {
                claims.put("sessionId", sessionId);
            }

            String renewedToken = jwtService.generateToken(claims, userDetails);
            ResponseCookie renewedCookie = ResponseCookie.from(ACCESS_TOKEN_COOKIE_NAME, renewedToken)
                    .httpOnly(true)
                    .secure(cookieSecure)
                    .path("/")
                    .maxAge(jwtExpiration / 1000)
                    .sameSite("Lax")
                    .build();

            response.addHeader(HttpHeaders.SET_COOKIE, renewedCookie.toString());
        } catch (Exception e) {
            logger.warn("[JwtAuthFilter] Proactive access token renewal skipped: " + e.getMessage());
        }
    }

    private UserDetails resolveEffectiveUserDetails(HttpServletRequest request, CustomUserDetails actorDetails) {
        if (!actorDetails.hasRole("SUPER_ADMIN")) {
            return actorDetails;
        }

        String viewToken = extractCookie(request, USER_VIEW_COOKIE_NAME);
        if (viewToken == null) {
            return actorDetails;
        }

        try {
            if (!jwtService.isTokenValid(viewToken, actorDetails)) {
                return actorDetails;
            }

            String actorUserId = jwtService.extractClaim(viewToken, claims -> claims.get("actorUserId", String.class));
            if (actorUserId == null || !actorUserId.equals(actorDetails.getActorId().toString())) {
                return actorDetails;
            }

            String targetUserId = jwtService.extractClaim(viewToken, claims -> claims.get("targetUserId", String.class));
            if (targetUserId == null) {
                return actorDetails;
            }

            CustomUserDetails targetDetails = userDetailsService.loadUserById(UUID.fromString(targetUserId));
            if (targetDetails.hasRole("SUPER_ADMIN")) {
                return actorDetails;
            }

            return new CustomUserDetails(
                    targetDetails.getUser(),
                    actorDetails.getUser(),
                    jwtService.extractClaim(viewToken, claims -> claims.get("purpose", String.class)),
                    jwtService.extractClaim(viewToken, claims -> claims.get("targetRole", String.class)),
                    jwtService.extractClaim(viewToken, claims -> claims.get("startedAt", String.class))
            );
        } catch (Exception ignored) {
            return actorDetails;
        }
    }

    private void writeSessionReplacedError(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"success\":false,\"statusCode\":401,\"message\":\"SESSION_REPLACED\",\"data\":null}");
    }

    private String extractJwtFromCookie(HttpServletRequest request) {
        return extractCookie(request, ACCESS_TOKEN_COOKIE_NAME);
    }

    private String extractCookie(HttpServletRequest request, String cookieName) {
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (cookieName.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
