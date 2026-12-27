package com.finledger.user;

import com.finledger.security.AppPrincipal;
import com.finledger.user.UserDtos.LoginRequest;
import com.finledger.user.UserDtos.RegisterRequest;
import com.finledger.user.UserDtos.UserView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private final AuthService auth;
    private final UserRepository users;
    private final SecurityContextRepository contexts;

    AuthController(AuthService auth, UserRepository users, SecurityContextRepository contexts) {
        this.auth = auth;
        this.users = users;
        this.contexts = contexts;
    }

    /** Makes Spring Security send the XSRF-TOKEN cookie; the SPA calls this once before its first POST. */
    @GetMapping("/csrf")
    Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    UserView register(@Valid @RequestBody RegisterRequest body, HttpServletRequest req, HttpServletResponse res) {
        User user = auth.register(body);
        startSession(user, req, res);
        return UserView.of(user);
    }

    @PostMapping("/login")
    UserView login(@Valid @RequestBody LoginRequest body, HttpServletRequest req, HttpServletResponse res) {
        User user = auth.authenticate(body.email(), body.password());
        startSession(user, req, res);
        return UserView.of(user);
    }

    @GetMapping("/me")
    UserView me(@AuthenticationPrincipal AppPrincipal me) {
        return users.findById(me.id()).map(UserView::of).orElseThrow();
    }

    /** Rotates the session id (prevents session fixation) and stores the authenticated principal in the session. */
    private void startSession(User user, HttpServletRequest req, HttpServletResponse res) {
        req.getSession(true);
        req.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(AppPrincipal.of(user).toAuthentication());
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, req, res);
    }
}
