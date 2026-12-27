package com.finledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Entry point. Login is handled by {@link com.finledger.user.AuthService}, so the default in-memory user is disabled. */
@EnableScheduling
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class FinLedgerApplication {
    public static void main(String[] args) {
        SpringApplication.run(FinLedgerApplication.class, args);
    }
}
