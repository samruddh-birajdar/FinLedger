package com.finledger.user;

import com.finledger.common.ApiException;
import com.finledger.ledger.LedgerService;
import com.finledger.user.UserDtos.RegisterRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration and password verification. Session handling lives in {@link AuthController}. */
@Service
public class AuthService {
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final LedgerService ledger;
    /** Used to spend the same time on unknown e-mail addresses, so response time does not reveal which exist. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, LedgerService ledger) {
        this.users = users;
        this.encoder = encoder;
        this.ledger = ledger;
        this.dummyHash = encoder.encode("timing-equaliser-" + System.nanoTime());
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** Creates a USER account and its wallet in one transaction. */
    @Transactional
    public User register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("EMAIL_TAKEN", "An account with this email already exists");
        }
        User user = users.save(new User(email, request.fullName().trim(), encoder.encode(request.password()), Role.USER));
        ledger.openWallet(user);
        log.info("Registered user {}", user.getId());
        return user;
    }

    /**
     * Verifies credentials. Failed attempts are committed even though an exception is thrown (noRollbackFor),
     * otherwise the lockout counter would never increase.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public User authenticate(String rawEmail, String password) {
        Instant now = Instant.now();
        User user = users.findByEmail(normalizeEmail(rawEmail)).orElse(null);
        if (user == null) {
            encoder.matches(password, dummyHash);
            throw invalidCredentials();
        }
        if (user.isLocked(now)) {
            long minutes = Math.max(1, Duration.between(now, user.getLockedUntil()).toMinutes() + 1);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "ACCOUNT_LOCKED",
                "Too many failed sign-in attempts. Try again in " + minutes + " minute(s)");
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            user.recordFailedLogin(now);
            log.info("Failed sign-in for user {}", user.getId());
            throw invalidCredentials();
        }
        if (!user.isEnabled()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED",
                "This account has been disabled. Contact an administrator");
        }
        user.recordSuccessfulLogin();
        return user;
    }

    private static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Incorrect email or password");
    }
}
