package com.finledger.ledger;

import com.finledger.common.DateRange;
import com.finledger.common.PageResponse;
import com.finledger.ledger.LedgerDtos.*;
import com.finledger.payment.IdempotencyKey;
import com.finledger.security.AppPrincipal;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class LedgerController {
    private final LedgerService ledger;
    private final LedgerQueryService queries;
    private final DepositService deposits;

    LedgerController(LedgerService ledger, LedgerQueryService queries, DepositService deposits) {
        this.ledger = ledger;
        this.queries = queries;
        this.deposits = deposits;
    }

    /** The signed-in user's wallet. */
    @GetMapping("/api/ledger/account")
    AccountView myAccount(@AuthenticationPrincipal AppPrincipal me) {
        return AccountView.of(ledger.walletOf(me.id()));
    }

    /** Debits and credits on the signed-in user's wallet, newest first, with running balance. */
    @GetMapping("/api/ledger/statement")
    PageResponse<StatementLine> myStatement(@AuthenticationPrincipal AppPrincipal me,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return queries.statement(ledger.walletOf(me.id()).getId(), DateRange.of(from, to), page, size);
    }

    @GetMapping("/api/admin/ledger/accounts")
    List<AccountView> accounts() {
        return queries.accounts();
    }

    @GetMapping("/api/admin/ledger/accounts/{id}/statement")
    PageResponse<StatementLine> accountStatement(@PathVariable Long id,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return queries.statement(id, DateRange.of(from, to), page, size);
    }

    @GetMapping("/api/admin/ledger/entries")
    PageResponse<EntryView> journal(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                    @RequestParam(required = false) EntryType type,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        return queries.journal(DateRange.of(from, to), type, page, size);
    }

    @GetMapping("/api/admin/ledger/integrity")
    IntegrityReport integrity() {
        return queries.integrity();
    }

    @PostMapping("/api/admin/deposits")
    ResponseEntity<DepositView> deposit(@AuthenticationPrincipal AppPrincipal me,
                                        @RequestHeader("Idempotency-Key") String key,
                                        @Valid @RequestBody DepositRequest body) {
        var result = deposits.deposit(me, IdempotencyKey.require(key), body);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
            .header("Idempotent-Replayed", String.valueOf(result.replayed()))
            .body(result.deposit());
    }
}
