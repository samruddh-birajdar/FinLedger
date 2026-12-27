package com.finledger.security;

import com.finledger.user.Role;
import com.finledger.user.User;
import java.io.Serializable;
import java.security.Principal;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** The logged-in user as stored in the HTTP session. Contains no password material. */
public record AppPrincipal(Long id, String email, String fullName, Role role) implements Principal, Serializable {
    public static AppPrincipal of(User user) {
        return new AppPrincipal(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }

    public boolean isAdmin() { return role == Role.ADMIN; }

    @Override
    public String getName() { return email; }

    public Authentication toAuthentication() {
        return UsernamePasswordAuthenticationToken.authenticated(this, null,
            List.of(new SimpleGrantedAuthority(role.authority())));
    }
}
