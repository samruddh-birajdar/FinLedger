package com.finledger.user;

import com.finledger.common.PageResponse;
import com.finledger.security.AppPrincipal;
import com.finledger.user.UserDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class UserController {
    private final UserService service;

    UserController(UserService service) { this.service = service; }

    @PutMapping("/api/profile")
    UserView updateProfile(@AuthenticationPrincipal AppPrincipal me, @Valid @RequestBody UpdateProfileRequest body) {
        return UserView.of(service.updateProfile(me, body.fullName()));
    }

    @PostMapping("/api/profile/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@AuthenticationPrincipal AppPrincipal me, @Valid @RequestBody ChangePasswordRequest body) {
        service.changePassword(me, body);
    }

    @GetMapping("/api/admin/users")
    PageResponse<AdminUserView> users(@RequestParam(required = false) String q,
                                      @RequestParam(required = false) Role role,
                                      @RequestParam(required = false) Boolean enabled,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        return service.search(q, role, enabled, page, size);
    }

    @PatchMapping("/api/admin/users/{id}")
    AdminUserView update(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id,
                         @RequestBody AdminUpdateUserRequest body) {
        return service.adminUpdate(me, id, body);
    }
}
