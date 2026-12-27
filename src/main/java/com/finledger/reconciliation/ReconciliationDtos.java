package com.finledger.reconciliation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public final class ReconciliationDtos {
    private ReconciliationDtos() {}

    public record RunView(Long id, String fileName, Long reprocessOf, Long uploadedBy, int totalRows, int matched,
                          int alreadySettled, int mismatched, int notFound, int duplicates, int invalid,
                          int invalidState, int missingInFile, Instant createdAt) {
        static RunView of(ReconciliationRun r) {
            return new RunView(r.getId(), r.getFileName(), r.getReprocessOf(), r.getUploadedBy(), r.getTotalRows(),
                r.getMatched(), r.getAlreadySettled(), r.getMismatched(), r.getNotFound(), r.getDuplicates(),
                r.getInvalid(), r.getInvalidState(), r.getMissingInFile(), r.getCreatedAt());
        }
    }

    public record RecordView(Long id, Long runId, Integer lineNumber, String reference, BigDecimal reportedAmount,
                             BigDecimal expectedAmount, Long paymentId, Outcome outcome, String message,
                             ReviewStatus reviewStatus, String reviewNote, Instant reviewedAt) {
        static RecordView of(ReconciliationRecord r) {
            return new RecordView(r.getId(), r.getRun().getId(), r.getLineNumber(), r.getReference(),
                r.getReportedAmount(), r.getExpectedAmount(), r.getPaymentId(), r.getOutcome(), r.getMessage(),
                r.getReviewStatus(), r.getReviewNote(), r.getReviewedAt());
        }
    }

    public record ResolveRequest(@NotBlank(message = "Explain how the exception was resolved")
                                 @Size(min = 3, max = 500) String note) {}
}
