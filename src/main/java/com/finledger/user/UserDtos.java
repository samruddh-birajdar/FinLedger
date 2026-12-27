package com.finledger.user;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;

/** Request and response bodies of the user module. Password hashes are never part of a response. */
public final class UserDtos {
    private UserDtos() {}

    static final String PASSWORD_RULE = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$";
    static final String PASSWORD_MESSAGE = "Use 8 to 72 characters with at least one letter and one digit";

    public record RegisterRequest(
        @NotBlank @Email(message = "Enter a valid email address") @Size(max = 254) String email,
        @NotBlank(message = "Enter your full name") @Size(min = 2, max = 100) String fullName,
        @NotNull @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String password) {}

    public record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}

    public record UpdateProfileRequest(@NotBlank(message = "Enter your full name") @Size(min = 2, max = 100) String fullName) {}

    public record ChangePasswordRequest(
        @NotBlank String currentPassword,
        @NotNull @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String newPassword) {}

    public record AdminUpdateUserRequest(Role role, Boolean enabled, Boolean unlock) {}

    public record UserView(Long id, String email, String fullName, Role role, Instant createdAt) {
        static UserView of(User u) { return new UserView(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getCreatedAt()); }
    }

    public record AdminUserView(Long id, String email, String fullName, Role role, boolean enabled, boolean locked,
                                Instant createdAt, String walletCode, BigDecimal walletBalance) {}
}
