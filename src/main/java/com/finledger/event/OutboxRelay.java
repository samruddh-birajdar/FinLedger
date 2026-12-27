package com.finledger.event;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Optional relay (events.enabled=true) that publishes outbox events to Kafka topic "payments".
 * A Redis lease stops two instances sending the same event at once; the row is marked sent only after Kafka
 * acknowledges it. Failures back off exponentially; after three failures the event goes to "payments.dlt".
 * Delivery is at least once, so consumers de-duplicate on the record key (the event id).
 */
@Component
@ConditionalOnProperty(name = "events.enabled", havingValue = "true")
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
        "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end", Long.class);

    @PersistenceContext
    private EntityManager db;
    private final TransactionTemplate tx;
    private final StringRedisTemplate redis;
    private final KafkaTemplate<String, String> kafka;

    OutboxRelay(TransactionTemplate tx, StringRedisTemplate redis, KafkaTemplate<String, String> kafka) {
        this.tx = tx;
        this.redis = redis;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${events.interval:3000}", initialDelayString = "${events.interval:3000}")
    public void publish() {
        List<String> ids = tx.execute(t -> db.createQuery(
                "select e.eventId from OutboxEvent e where e.sent = false and e.due <= :now order by e.due", String.class)
            .setParameter("now", Instant.now()).setMaxResults(20).getResultList());
        for (String id : ids == null ? List.<String>of() : ids) {
            String key = "finledger:lease:" + id;
            String token = UUID.randomUUID().toString();
            if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, Duration.ofSeconds(25)))) continue;
            try {
                tx.executeWithoutResult(t -> send(id));
            } finally {
                redis.execute(RELEASE, List.of(key), token);
            }
        }
    }

    private void send(String id) {
        OutboxEvent e = db.find(OutboxEvent.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (e == null || e.sent || e.due.isAfter(Instant.now())) return;
        try {
            kafka.send(e.attempts >= 3 ? "payments.dlt" : "payments", id, e.payload).get(15, TimeUnit.SECONDS);
            e.sent = true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        } catch (Exception ex) {
            e.attempts++;
            e.due = Instant.now().plusSeconds(1L << Math.min(8, e.attempts));
            log.warn("Delivery deferred for {} (attempt {})", id, e.attempts, ex);
        }
    }
}
