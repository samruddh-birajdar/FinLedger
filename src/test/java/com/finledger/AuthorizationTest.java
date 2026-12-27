package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finledger.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Role-based access control and ownership checks. */
class AuthorizationTest extends IntegrationTest {

    @Test
    void anonymousCallersGet401() throws Exception {
        mvc.perform(get("/api/payments")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/stats")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/ledger/account")).andExpect(status().isUnauthorized());
    }

    @Test
    void regularUsersCannotReachAdminEndpoints() throws Exception {
        var user = newUser();
        mvc.perform(get("/api/admin/stats").with(as(user))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/users").with(as(user))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/payments").with(as(user))).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/deposits").with(as(user)).header("Idempotency-Key", key())
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + user.id() + ",\"amount\":1000}"))
            .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/admin/reconciliation/runs").file("file", "reference,amount\nPAY-1,1".getBytes()).with(as(user)))
            .andExpect(status().isForbidden());
        assertThat(walletBalance(user)).isZero();
    }

    @Test
    void adminsCanReachAdminEndpoints() throws Exception {
        var admin = newAdmin();
        mvc.perform(get("/api/admin/stats").with(as(admin))).andExpect(status().isOk())
            .andExpect(jsonPath("$.ledgerConsistent").value(true));
        mvc.perform(get("/api/admin/users").with(as(admin))).andExpect(status().isOk());
    }

    @Test
    void usersCannotSeeOrCancelOtherUsersPayments() throws Exception {
        var owner = fundedUser("1000");
        var paymentId = payments.create(owner, key(), payment("100")).payment().getId();
        var stranger = newUser();
        mvc.perform(get("/api/payments/" + paymentId).with(as(stranger))).andExpect(status().isNotFound());
        mvc.perform(post("/api/payments/" + paymentId + "/cancel").with(as(stranger))).andExpect(status().isNotFound());
        mvc.perform(get("/api/payments").with(as(stranger))).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/payments/" + paymentId).with(as(owner))).andExpect(status().isOk());
        mvc.perform(get("/api/payments/" + paymentId).with(as(newAdmin()))).andExpect(status().isOk())
            .andExpect(jsonPath("$.ownerEmail").value(owner.email()));
    }

    @Test
    void disablingAUserEndsTheirSessionImmediately() throws Exception {
        var admin = newAdmin();
        var user = newUser();
        mvc.perform(get("/api/dashboard").with(as(user))).andExpect(status().isOk());
        mvc.perform(patch("/api/admin/users/" + user.id()).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(get("/api/dashboard").with(as(user))).andExpect(status().isUnauthorized());
    }

    @Test
    void promotionTakesEffectWithoutLoggingInAgain() throws Exception {
        var admin = newAdmin();
        var user = newUser();
        mvc.perform(get("/api/admin/stats").with(as(user))).andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/users/" + user.id()).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"role\":\"ADMIN\"}")).andExpect(status().isOk());
        assertThat(users.findById(user.id()).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
        // The session still says USER; the filter refreshes it from the database.
        mvc.perform(get("/api/admin/stats").with(as(user))).andExpect(status().isOk());
    }

    @Test
    void adminsCannotDisableOrDemoteThemselves() throws Exception {
        var admin = newAdmin();
        mvc.perform(patch("/api/admin/users/" + admin.id()).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":false}")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SELF_LOCKOUT"));
        mvc.perform(patch("/api/admin/users/" + admin.id()).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"role\":\"USER\"}")).andExpect(status().isConflict());
    }
}
