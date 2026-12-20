package com.toystore.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class LoginAttemptFilter extends OncePerRequestFilter {

    private final LoginAttemptService loginAttemptService;
    private final AntPathRequestMatcher loginPost =
        new AntPathRequestMatcher("/dang-nhap", HttpMethod.POST.name());

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !loginPost.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String identifier = request.getParameter("identifier");
        if (loginAttemptService.isBlocked(identifier, request.getRemoteAddr())) {
            response.sendRedirect(request.getContextPath() + "/dang-nhap?locked");
            return;
        }
        filterChain.doFilter(request, response);
    }
}
