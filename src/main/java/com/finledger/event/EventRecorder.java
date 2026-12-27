package com.finledger.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes outbox events. Must run inside the business transaction so the event and the change commit together. */
@Component
public class EventRecorder {
    @PersistenceContext
    private EntityManager em;
    private final ObjectMapper json;

    public EventRecorder(ObjectMapper json) { this.json = json; }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String type, String reference, Map<String, ?> data) {
        try {
            em.persist(new OutboxEvent(reference + ":" + type, type, json.writeValueAsString(data)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialise event " + type, e);
        }
    }
}
