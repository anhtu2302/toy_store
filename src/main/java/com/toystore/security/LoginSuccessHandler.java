package com.toystore.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Locale;

@Component
@RequiredArgsConstructor
public class LoginSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private final LoginAttemptService loginAttemptService;
    private final RequestCache requestCache = new HttpSessionRequestCache();

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication)
            throws IOException, ServletException {
        loginAttemptService.clear(
            request.getParameter("identifier"), request.getRemoteAddr()
        );
        SavedRequest saved = requestCache.getRequest(request, response);
        if (saved != null && isNonPageRequest(saved.getRedirectUrl())) {
            requestCache.removeRequest(request, response);
        }
        setDefaultTargetUrl(request.getContextPath() + "/");
        super.onAuthenticationSuccess(request, response, authentication);
    }

    private boolean isNonPageRequest(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        int q = lower.indexOf('?');
        String path = q >= 0 ? lower.substring(0, q) : lower;
        return path.endsWith(".js") || path.endsWith(".css") || path.endsWith(".ico")
            || path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".svg")
            || path.endsWith(".map") || path.contains("/api/") || path.contains("service_worker");
    }
}
