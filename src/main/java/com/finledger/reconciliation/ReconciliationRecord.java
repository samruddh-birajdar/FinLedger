package com.finledger.reconciliation;

import com.finledger.common.ApiException;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

/** The outcome for one settlement row, or for one payment that was missing from the file. */
@Entity
@Table(name = "reconciliation_records")
public class ReconciliationRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "run_id")
    private ReconciliationRun run;
    @Column(name = "line_number")
    private Integer lineNumber;
    @Column(length = 64)
    private String reference;
    @Column(name = "reported_amount", precision = 19, scale = 2)
    private BigDecimal reportedAmount;
    @Column(name = "expected_amount", precision = 19, scale = 2)
    private BigDecimal expectedAmount;
    @Column(name = "payment_id")
    private Long paymentId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30)
    private Outcome outcome;
    @Column(nullable = false, length = 200)
    private String message;
    @Enumerated(EnumType.STRING) @Column(name = "review_status", nullable = false, length = 20)
    private ReviewStatus reviewStatus;
    @Column(name = "review_note", length = 500)
    private String reviewNote;
    @Column(name = "reviewed_by")
    private Long reviewedBy;
    @Column(name = "reviewed_at")
    private Instant reviewedAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ReconciliationRecord() {}

    ReconciliationRecord(ReconciliationRun run, Integer lineNumber, String reference, BigDecimal reportedAmount,
                         BigDecimal expectedAmount, Long paymentId, Outcome outcome, String message) {
        this.run = run;
        this.lineNumber = lineNumber;
        this.reference = reference;
        this.reportedAmount = reportedAmount;
        this.expectedAmount = expectedAmount;
        this.paymentId = paymentId;
        this.outcome = outcome;
        this.message = message.length() > 200 ? message.substring(0, 200) : message;
        this.reviewStatus = outcome.needsReview() ? ReviewStatus.OPEN : ReviewStatus.NOT_REQUIRED;
    }

    void resolve(Long adminId, String note) {
        if (reviewStatus != ReviewStatus.OPEN) {
            throw ApiException.conflict("NOT_OPEN", "Only open exceptions can be resolved");
        }
        reviewStatus = ReviewStatus.RESOLVED;
        reviewNote = note;
        reviewedBy = adminId;
        reviewedAt = Instant.now();
    }

    public Long getId() { return id; }
    public ReconciliationRun getRun() { return run; }
    public Integer getLineNumber() { return lineNumber; }
    public String getReference() { return reference; }
    public BigDecimal getReportedAmount() { return reportedAmount; }
    public BigDecimal getExpectedAmount() { return expectedAmount; }
    public Long getPaymentId() { return paymentId; }
    public Outcome getOutcome() { return outcome; }
    public String getMessage() { return message; }
    public ReviewStatus getReviewStatus() { return reviewStatus; }
    public String getReviewNote() { return reviewNote; }
    public Long getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
