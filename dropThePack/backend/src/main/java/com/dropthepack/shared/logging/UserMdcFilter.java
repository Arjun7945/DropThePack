package com.dropthepack.shared.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Sits in the security chain right after the bearer-token filter. Once the JWT is verified it puts the user id in
 * the MDC (so every log line of the request, and of the listeners it triggers, names the user) and in a request
 * attribute for {@link RequestLoggingFilter}, which runs outside the security chain.
 *
 * <p>Not a {@code @Component}: it is added only inside the security chain by {@code SecurityConfig}.
 */
public class UserMdcFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)
                && auth.getName() != null) {
            MDC.put(RequestIds.MDC_USER_ID, auth.getName());
            request.setAttribute(RequestIds.ATTR_USER_ID, auth.getName());
        }
        chain.doFilter(request, response);
    }
}
