package com.fuzentrix.backend.service;

import com.fuzentrix.backend.security.CustomUserDetails;
import com.fuzentrix.backend.security.JwtAuthenticationFilter;
import com.fuzentrix.backend.security.JwtService;
import com.fuzentrix.backend.security.CustomUserDetailsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SingleStudentLoginTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private CustomUserDetailsService userDetailsService;

    @Mock
    private RedisSessionService redisSessionService;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private FilterChain filterChain;

    @InjectMocks
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void whenBypassPath_thenFilterChainContinues() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/auth/login");
        Cookie[] cookies = new Cookie[]{new Cookie("access_token", "valid-jwt")};
        when(request.getCookies()).thenReturn(cookies);

        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verify(jwtService, never()).extractUsername(anyString());
    }

    @Test
    void whenStudentSessionIsValid_thenAccessGranted() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/student/courses");
        Cookie[] cookies = new Cookie[]{new Cookie("access_token", "valid-jwt")};
        when(request.getCookies()).thenReturn(cookies);

        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        UserDetails userDetails = mock(UserDetails.class);
        SimpleGrantedAuthority studentAuth = new SimpleGrantedAuthority("STUDENT");
        when(userDetails.getAuthorities()).thenAnswer(inv -> Collections.singletonList(studentAuth));

        when(jwtService.extractUsername("valid-jwt")).thenReturn("student@example.com");
        when(userDetailsService.loadUserByUsername("student@example.com")).thenReturn(userDetails);
        when(jwtService.isTokenValid("valid-jwt", userDetails)).thenReturn(true);

        when(jwtService.extractClaim(eq("valid-jwt"), any())).thenReturn(userId.toString());
        when(jwtService.extractSessionId("valid-jwt")).thenReturn(sessionId.toString());

        when(redisSessionService.getActiveSession(userId.toString())).thenReturn(sessionId.toString());

        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void whenStudentSessionIsInvalid_thenBlockWithSessionReplaced() throws Exception {
        when(request.getRequestURI()).thenReturn("/api/v1/student/courses");
        Cookie[] cookies = new Cookie[]{new Cookie("access_token", "valid-jwt")};
        when(request.getCookies()).thenReturn(cookies);

        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID activeSessionId = UUID.randomUUID(); // Different session

        UserDetails userDetails = mock(UserDetails.class);
        SimpleGrantedAuthority studentAuth = new SimpleGrantedAuthority("STUDENT");
        when(userDetails.getAuthorities()).thenAnswer(inv -> Collections.singletonList(studentAuth));

        when(jwtService.extractUsername("valid-jwt")).thenReturn("student@example.com");
        when(userDetailsService.loadUserByUsername("student@example.com")).thenReturn(userDetails);
        when(jwtService.isTokenValid("valid-jwt", userDetails)).thenReturn(true);

        when(jwtService.extractClaim(eq("valid-jwt"), any())).thenReturn(userId.toString());
        when(jwtService.extractSessionId("valid-jwt")).thenReturn(sessionId.toString());

        when(redisSessionService.getActiveSession(userId.toString())).thenReturn(activeSessionId.toString());

        StringWriter out = new StringWriter();
        PrintWriter writer = new PrintWriter(out);
        when(response.getWriter()).thenReturn(writer);

        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        verify(response).setContentType("application/json");
        assertTrue(out.toString().contains("SESSION_REPLACED"));
        verify(filterChain, never()).doFilter(request, response);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
