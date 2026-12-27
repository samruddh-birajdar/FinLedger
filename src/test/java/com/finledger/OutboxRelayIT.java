package com.finledger;

import static org.assertj.core.api.Assertions.assertThat;

import com.finledger.event.OutboxRelay;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/** Optional event relay: outbox rows are published to Kafka (normal topic and dead-letter topic). Run with `mvn verify`. */
@Testcontainers
class OutboxRelayIT extends IntegrationTest {
    @Container static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    @Container static KafkaContainer kafka = new KafkaContainer("apache/kafka-native:3.9.1");

    @DynamicPropertySource
    static void events(DynamicPropertyRegistry r) {
        r.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        r.add("spring.data.redis.host", redis::getHost);
        r.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        r.add("events.enabled", () -> "true");
        r.add("events.interval", () -> "600000");
    }

    @Autowired OutboxRelay relay;

    @Test
    void publishesPendingEventsIncludingDeadLetters() {
        var user = fundedUser("100");
        var ok = payments.create(user, key(), payment("7")).payment();
        var dead = payments.create(user, key(), payment("8")).payment();
        jdbc.update("update outbox_events set attempts = 3 where event_id = ?", dead.getReference() + ":PAYMENT_CREATED");
        relay.publish();
        while (jdbc.queryForObject("select count(*) from outbox_events where not sent and due <= now()", Integer.class) > 0) {
            relay.publish();
        }
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where sent and event_id in (?, ?)", Integer.class,
            ok.getReference() + ":PAYMENT_CREATED", dead.getReference() + ":PAYMENT_CREATED")).isEqualTo(2);
    }
}
