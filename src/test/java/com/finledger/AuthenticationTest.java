package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

/** Registration, login, logout, password hashing, lockout and CSRF, exercised over HTTP. */
class AuthenticationTest extends IntegrationTest {

    private String json(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"fullName\":\"Asha Rao\"}";
    }

    @Test
    void registerCreatesUserWithHashedPasswordAndWallet() throws Exception {
        String email = uniqueEmail("Reg").toUpperCase();
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value(email.toLowerCase()))
            .andExpect(jsonPath("$.role").value("USER"))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());

        var user = users.findByEmail(email.toLowerCase()).orElseThrow();
        assertThat(user.getPasswordHash()).startsWith("$2").isNotEqualTo(PASSWORD);
        assertThat(encoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
        assertThat(ledger.walletOf(user.getId()).getBalance()).isZero();
    }

    @Test
    void duplicateEmailAndWeakPasswordAreRejected() throws Exception {
        String email = uniqueEmail("dup");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)))
            .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(uniqueEmail("weak"), "short")))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.password").exists());
    }

    @Test
    void loginSessionAndLogout() throws Exception {
        String email = uniqueEmail("login");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)));

        var session = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
        mvc.perform(get("/api/dashboard").session(session)).andExpect(status().isOk());

        mvc.perform(post("/api/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void wrongPasswordIsRejectedAndFiveFailuresLockTheAccount() throws Exception {
        String email = uniqueEmail("lock");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)));
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(email, "Wrong-pass-9")))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        // Even the correct password is refused while locked.
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(email, PASSWORD)))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
    }

    @Test
    void unknownEmailGivesTheSameErrorAsAWrongPassword() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json(uniqueEmail("nobody"), PASSWORD)))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void stateChangingRequestsNeedACsrfToken() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(json(uniqueEmail("csrf"), PASSWORD)))
            .andExpect(status().isForbidden());
        var user = newUser();
        mvc.perform(post("/api/payments").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                .authentication(user.toAuthentication()))
                .header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isForbidden());
    }


    @Test
    void profileUpdateAndPasswordChange() throws Exception {
        var user = newUser();
        mvc.perform(put("/api/profile").with(as(user)).contentType(MediaType.APPLICATION_JSON).content("{\"fullName\":\"New Name\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("New Name"));
        mvc.perform(post("/api/profile/password").with(as(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"nope\",\"newPassword\":\"Another-pass-2\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        mvc.perform(post("/api/profile/password").with(as(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"Another-pass-2\"}"))
            .andExpect(status().isNoContent());
        assertThat(encoder.matches("Another-pass-2", users.findById(user.id()).orElseThrow().getPasswordHash())).isTrue();
    }
}
