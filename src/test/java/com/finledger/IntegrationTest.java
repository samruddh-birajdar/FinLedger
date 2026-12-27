package com.finledger;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import com.finledger.ledger.DepositService;
import com.finledger.ledger.LedgerDtos.DepositRequest;
import com.finledger.ledger.LedgerService;
import com.finledger.payment.PaymentDtos.CreatePaymentRequest;
import com.finledger.payment.PaymentService;
import com.finledger.security.AppPrincipal;
import com.finledger.user.AuthService;
import com.finledger.user.Role;
import com.finledger.user.User;
import com.finledger.user.UserDtos.RegisterRequest;
import com.finledger.user.UserRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base class for integration tests. Starts one real PostgreSQL 16 container for the whole test run (Testcontainers),
 * and Flyway builds the schema from the production migrations. There is no in-memory database substitute.
 * Each test creates its own users, so tests do not depend on each other.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class IntegrationTest {
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    public static final String PASSWORD = "Secret-pass-1";

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected TransactionTemplate tx;
    @Autowired protected UserRepository users;
    @Autowired protected AuthService auth;
    @Autowired protected PasswordEncoder encoder;
    @Autowired protected LedgerService ledger;
    @Autowired protected DepositService deposits;
    @Autowired protected PaymentService payments;

    protected static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    protected AppPrincipal newUser() {
        return AppPrincipal.of(auth.register(new RegisterRequest(uniqueEmail("user"), "Test User", PASSWORD)));
    }

    protected AppPrincipal newAdmin() {
        return AppPrincipal.of(users.save(new User(uniqueEmail("admin"), "Test Admin", encoder.encode(PASSWORD), Role.ADMIN)));
    }

    protected void fund(AppPrincipal admin, AppPrincipal user, String amount) {
        deposits.deposit(admin, UUID.randomUUID().toString(), new DepositRequest(user.id(), new BigDecimal(amount), "test funds"));
    }

    protected AppPrincipal fundedUser(String amount) {
        AppPrincipal user = newUser();
        fund(newAdmin(), user, amount);
        return user;
    }

    protected static CreatePaymentRequest payment(String amount) {
        return new CreatePaymentRequest("Acme Supplies", "ACC123456", new BigDecimal(amount), "Invoice");
    }

    protected static String key() {
        return UUID.randomUUID().toString();
    }

    protected BigDecimal walletBalance(AppPrincipal user) {
        return ledger.walletOf(user.id()).getBalance();
    }

    /** Signs a MockMvc request in as the given principal and adds a valid CSRF token. */
    protected static RequestPostProcessor as(AppPrincipal principal) {
        return request -> csrf().postProcessRequest(authentication(principal.toAuthentication()).postProcessRequest(request));
    }
}
