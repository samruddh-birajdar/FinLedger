package com.finledger.event;

import jakarta.persistence.*;
import java.time.Instant;

/** An event saved in the same database transaction as the change it describes (transactional outbox pattern). */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id @Column(name = "event_id", length = 100)
    String eventId;
    @Column(name = "event_type", nullable = false, length = 40)
    String eventType;
    @Column(nullable = false, columnDefinition = "text")
    String payload;
    @Column(nullable = false)
    int attempts;
    @Column(nullable = false)
    boolean sent;
    @Column(nullable = false)
    Instant due = Instant.now();
    @Column(name = "created_at", nullable = false)
    Instant createdAt = Instant.now();

    protected OutboxEvent() {}

    OutboxEvent(String eventId, String eventType, String payload) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.payload = payload;
    }
}
