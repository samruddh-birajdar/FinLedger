package com.finledger.payment;

import com.finledger.common.DateRange;
import com.finledger.common.PageResponse;
import com.finledger.payment.PaymentDtos.*;
import com.finledger.security.AppPrincipal;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class PaymentController {
    private final PaymentService payments;

    PaymentController(PaymentService payments) { this.payments = payments; }

    /**
     * 201 Created: new payment processed. 200 OK: replay of an earlier request with the same Idempotency-Key.
     * 422: payment recorded as FAILED (insufficient funds). 409: key reused with different details.
     */
    @PostMapping("/api/payments")
    ResponseEntity<PaymentView> create(@AuthenticationPrincipal AppPrincipal me,
                                       @RequestHeader("Idempotency-Key") String key,
                                       @Valid @RequestBody CreatePaymentRequest body) {
        var result = payments.create(me, IdempotencyKey.require(key), body);
        HttpStatus status = result.payment().getStatus() == PaymentStatus.FAILED ? HttpStatus.UNPROCESSABLE_ENTITY
            : result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
            .header("Idempotent-Replayed", String.valueOf(result.replayed()))
            .body(PaymentView.of(result.payment()));
    }

    @GetMapping("/api/payments")
    PageResponse<PaymentView> mine(@AuthenticationPrincipal AppPrincipal me,
                                   @RequestParam(required = false) PaymentStatus status,
                                   @RequestParam(required = false) String q,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(required = false) BigDecimal minAmount,
                                   @RequestParam(required = false) BigDecimal maxAmount,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "20") int size,
                                   @RequestParam(defaultValue = "createdAt") String sort,
                                   @RequestParam(defaultValue = "desc") String dir) {
        var filter = new PaymentService.Filter(me.id(), status, q, DateRange.of(from, to), minAmount, maxAmount);
        return payments.search(filter, page, size, sort, dir);
    }

    @GetMapping("/api/admin/payments")
    PageResponse<PaymentView> all(@RequestParam(required = false) Long userId,
                                  @RequestParam(required = false) PaymentStatus status,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @RequestParam(required = false) BigDecimal minAmount,
                                  @RequestParam(required = false) BigDecimal maxAmount,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size,
                                  @RequestParam(defaultValue = "createdAt") String sort,
                                  @RequestParam(defaultValue = "desc") String dir) {
        var filter = new PaymentService.Filter(userId, status, q, DateRange.of(from, to), minAmount, maxAmount);
        return payments.search(filter, page, size, sort, dir);
    }

    @GetMapping("/api/payments/{id}")
    PaymentDetail detail(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        return payments.detail(me, id);
    }

    @PostMapping("/api/payments/{id}/cancel")
    PaymentView cancel(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id) {
        return PaymentView.of(payments.cancel(me, id));
    }
}
