package com.finledger.ledger;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.Immutable;

/** The header of one balanced posting. Immutable: corrections are new entries, never updates. */
@Entity
@Immutable
@Table(name = "journal_entries")
public class JournalEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING) @Column(name = "entry_type", nullable = false, length = 30)
    private EntryType entryType;
    @Column(name = "source_id", nullable = false)
    private Long sourceId;
    @Column(name = "source_reference", nullable = false, length = 30)
    private String sourceReference;
    @Column(nullable = false, length = 200)
    private String description;
    @Column(name = "created_by")
    private Long createdBy;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @OneToMany(mappedBy = "entry", cascade = CascadeType.PERSIST)
    @OrderBy("id")
    private List<JournalLine> lines = new ArrayList<>();

    protected JournalEntry() {}

    JournalEntry(EntryType entryType, Long sourceId, String sourceReference, String description, Long createdBy) {
        this.entryType = entryType;
        this.sourceId = sourceId;
        this.sourceReference = sourceReference;
        this.description = description;
        this.createdBy = createdBy;
    }

    void addLine(JournalLine line) { lines.add(line); }

    public Long getId() { return id; }
    public EntryType getEntryType() { return entryType; }
    public Long getSourceId() { return sourceId; }
    public String getSourceReference() { return sourceReference; }
    public String getDescription() { return description; }
    public Long getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public List<JournalLine> getLines() { return lines; }
}
