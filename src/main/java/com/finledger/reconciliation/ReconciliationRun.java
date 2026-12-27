package com.finledger.reconciliation;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Map;

/** One processed settlement file. Created only when processing succeeded (processing is all-or-nothing). */
@Entity
@Table(name = "reconciliation_runs")
public class ReconciliationRun {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;
    @Column(name = "file_hash", nullable = false, length = 64)
    private String fileHash;
    @Column(name = "reprocess_of")
    private Long reprocessOf;
    @Column(name = "uploaded_by", nullable = false)
    private Long uploadedBy;
    @Column(name = "total_rows", nullable = false) private int totalRows;
    @Column(nullable = false) private int matched;
    @Column(name = "already_settled", nullable = false) private int alreadySettled;
    @Column(nullable = false) private int mismatched;
    @Column(name = "not_found", nullable = false) private int notFound;
    @Column(nullable = false) private int duplicates;
    @Column(nullable = false) private int invalid;
    @Column(name = "invalid_state", nullable = false) private int invalidState;
    @Column(name = "missing_in_file", nullable = false) private int missingInFile;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ReconciliationRun() {}

    ReconciliationRun(String fileName, String fileHash, Long reprocessOf, Long uploadedBy) {
        this.fileName = fileName;
        this.fileHash = fileHash;
        this.reprocessOf = reprocessOf;
        this.uploadedBy = uploadedBy;
    }

    void count(Map<Outcome, Integer> counts, int totalRows) {
        this.totalRows = totalRows;
        matched = counts.getOrDefault(Outcome.MATCHED, 0);
        alreadySettled = counts.getOrDefault(Outcome.ALREADY_SETTLED, 0);
        mismatched = counts.getOrDefault(Outcome.AMOUNT_MISMATCH, 0);
        notFound = counts.getOrDefault(Outcome.NOT_FOUND, 0);
        duplicates = counts.getOrDefault(Outcome.DUPLICATE_IN_FILE, 0);
        invalid = counts.getOrDefault(Outcome.INVALID_ROW, 0);
        invalidState = counts.getOrDefault(Outcome.INVALID_STATE, 0);
        missingInFile = counts.getOrDefault(Outcome.MISSING_IN_FILE, 0);
    }

    public Long getId() { return id; }
    public String getFileName() { return fileName; }
    public String getFileHash() { return fileHash; }
    public Long getReprocessOf() { return reprocessOf; }
    public Long getUploadedBy() { return uploadedBy; }
    public int getTotalRows() { return totalRows; }
    public int getMatched() { return matched; }
    public int getAlreadySettled() { return alreadySettled; }
    public int getMismatched() { return mismatched; }
    public int getNotFound() { return notFound; }
    public int getDuplicates() { return duplicates; }
    public int getInvalid() { return invalid; }
    public int getInvalidState() { return invalidState; }
    public int getMissingInFile() { return missingInFile; }
    public Instant getCreatedAt() { return createdAt; }
}
