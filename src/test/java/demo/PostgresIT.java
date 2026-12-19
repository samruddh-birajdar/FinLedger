package demo;
import org.testcontainers.containers.*;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.junit.jupiter.Container;
import org.springframework.test.context.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class PostgresIT extends DeskTest {
    @Container static PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:15");
    @Container static GenericContainer<?> redis=new GenericContainer<>("redis:7").withExposedPorts(6379);
    @Container static KafkaContainer broker=new KafkaContainer("apache/kafka-native:3.9.1");
    @DynamicPropertySource static void configure(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",pg::getJdbcUrl);
        r.add("spring.datasource.username",pg::getUsername);
        r.add("spring.datasource.password",pg::getPassword);
        r.add("spring.kafka.bootstrap-servers",broker::getBootstrapServers);
        r.add("spring.data.redis.host",redis::getHost);
        r.add("spring.data.redis.port",()->redis.getMappedPort(6379));
        r.add("events.enabled",()->"true");
        r.add("events.interval",()->"600000");
    }
    @Autowired Outbox relay;
    @Test void deliver(){
        ledger.apply(ws,payment("RELAY",7));
        ledger.apply(ws,payment("DEAD",8));
        jdbc.update("update payment_event set attempts=3 where event_id=?",ws+":DEAD");
        relay.publish();
        assertEquals(2,jdbc.queryForObject("select count(*) from payment_event where sent and event_id like ?",Integer.class,ws+":%"));
    }
}
