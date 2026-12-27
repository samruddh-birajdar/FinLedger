package com.finledger.security;

import com.finledger.user.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Re-checks the session user against the database on every API request, so that disabling a user or changing
 * their role takes effect immediately instead of when their session expires.
 */
public class SessionUserFilter extends OncePerRequestFilter {
    private final UserRepository users;
    private final SecurityContextRepository contexts;

    public SessionUserFilter(UserRepository users, SecurityContextRepository contexts) {
        this.users = users;
        this.contexts = contexts;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppPrincipal current) {
            var user = users.findById(current.id()).filter(u -> u.isEnabled()).orElse(null);
            if (user == null) {
                SecurityContextHolder.clearContext();
                var session = request.getSession(false);
                if (session != null) session.invalidate();
            } else {
                var fresh = AppPrincipal.of(user);
                if (!fresh.equals(current)) {
                    SecurityContext context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(fresh.toAuthentication());
                    SecurityContextHolder.setContext(context);
                    contexts.saveContext(context, request, response);
                }
            }
        }
        chain.doFilter(request, response);
    }
}
