package com.fuzentrix.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken != null) {
            // By reading the token, we force it to be loaded from the deferred repository.
            // This ensures the CsrfTokenRepository writes the cookie back correctly
            // on every single request, solving the SPA double-submit cookie clearing issue.
            csrfToken.getToken();
        }
        filterChain.doFilter(request, response);
    }
}
