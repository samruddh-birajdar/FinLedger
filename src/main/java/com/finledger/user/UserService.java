package com.finledger.user;

import com.finledger.common.ApiException;
import com.finledger.common.PageResponse;
import com.finledger.common.Paging;
import com.finledger.ledger.Account;
import com.finledger.ledger.AccountRepository;
import com.finledger.security.AppPrincipal;
import com.finledger.user.UserDtos.AdminUpdateUserRequest;
import com.finledger.user.UserDtos.AdminUserView;
import com.finledger.user.UserDtos.ChangePasswordRequest;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Profile changes for the signed-in user and user administration for admins. */
@Service
public class UserService {
    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository users;
    private final AccountRepository accounts;
    private final PasswordEncoder encoder;

    public UserService(UserRepository users, AccountRepository accounts, PasswordEncoder encoder) {
        this.users = users;
        this.accounts = accounts;
        this.encoder = encoder;
    }

    @Transactional
    public User updateProfile(AppPrincipal me, String fullName) {
        User user = load(me.id());
        user.rename(fullName.trim());
        return user;
    }

    @Transactional
    public void changePassword(AppPrincipal me, ChangePasswordRequest request) {
        User user = load(me.id());
        if (!encoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "The current password is incorrect");
        }
        if (encoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("SAME_PASSWORD", "Choose a password different from the current one");
        }
        user.changePassword(encoder.encode(request.newPassword()));
        log.info("User {} changed their password", user.getId());
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminUserView> search(String query, Role role, Boolean enabled, int page, int size) {
        Specification<User> spec = (root, cq, cb) -> {
            var where = new ArrayList<Predicate>();
            if (query != null && !query.isBlank()) {
                String like = "%" + query.trim().toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
                where.add(cb.or(cb.like(cb.lower(root.get("email")), like, '\\'),
                    cb.like(cb.lower(root.get("fullName")), like, '\\')));
            }
            if (role != null) where.add(cb.equal(root.get("role"), role));
            if (enabled != null) where.add(cb.equal(root.get("enabled"), enabled));
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<User> result = users.findAll(spec, Paging.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        Map<Long, Account> wallets = accounts.findByOwnerIdIn(result.map(User::getId).toList()).stream()
            .collect(Collectors.toMap(Account::getOwnerId, Function.identity()));
        Instant now = Instant.now();
        return PageResponse.of(result, u -> view(u, wallets.get(u.getId()), now));
    }

    @Transactional
    public AdminUserView adminUpdate(AppPrincipal admin, Long userId, AdminUpdateUserRequest request) {
        User user = load(userId);
        boolean self = user.getId().equals(admin.id());
        if (self && (Boolean.FALSE.equals(request.enabled()) || (request.role() != null && request.role() != Role.ADMIN))) {
            throw new ApiException(HttpStatus.CONFLICT, "SELF_LOCKOUT", "You cannot disable or demote your own account");
        }
        if (request.role() != null) user.changeRole(request.role());
        if (request.enabled() != null) user.setEnabled(request.enabled());
        if (Boolean.TRUE.equals(request.unlock())) user.unlock();
        log.info("Admin {} updated user {} (role={}, enabled={})", admin.id(), userId, user.getRole(), user.isEnabled());
        return view(user, accounts.findByOwnerId(userId).orElse(null), Instant.now());
    }

    User load(Long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
    }

    private static AdminUserView view(User u, Account wallet, Instant now) {
        return new AdminUserView(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.isEnabled(), u.isLocked(now),
            u.getCreatedAt(), wallet == null ? null : wallet.getCode(), wallet == null ? null : wallet.getBalance());
    }
}
