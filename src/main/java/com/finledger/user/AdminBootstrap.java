package com.finledger.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first administrator from FINLEDGER_ADMIN_EMAIL and FINLEDGER_ADMIN_PASSWORD when no administrator
 * exists yet. Nothing is created when the variables are empty, so no credentials are built into the application.
 */
@Component
class AdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;
    private final String name;

    AdminBootstrap(UserRepository users, PasswordEncoder encoder,
                   @Value("${finledger.admin.email:}") String email,
                   @Value("${finledger.admin.password:}") String password,
                   @Value("${finledger.admin.name:Administrator}") String name) {
        this.users = users;
        this.encoder = encoder;
        this.email = AuthService.normalizeEmail(email);
        this.password = password;
        this.name = name;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.existsByRole(Role.ADMIN)) return;
        if (email.isEmpty() || password.isEmpty()) {
            log.warn("No administrator exists. Set FINLEDGER_ADMIN_EMAIL and FINLEDGER_ADMIN_PASSWORD and restart to create one.");
            return;
        }
        if (!password.matches(UserDtos.PASSWORD_RULE)) {
            log.error("FINLEDGER_ADMIN_PASSWORD is too weak: {}. No administrator was created.", UserDtos.PASSWORD_MESSAGE);
            return;
        }
        var existing = users.findByEmail(email);
        if (existing.isPresent()) {
            existing.get().changeRole(Role.ADMIN);
            log.info("Promoted existing user {} to administrator", existing.get().getId());
        } else {
            users.save(new User(email, name, encoder.encode(password), Role.ADMIN));
            log.info("Created the initial administrator account");
        }
    }
}
