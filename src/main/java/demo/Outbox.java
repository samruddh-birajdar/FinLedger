package demo;

import jakarta.persistence.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

// Delivery is at least once. Consumers deduplicate by eventId.
@Component
@ConditionalOnProperty(name="events.enabled",havingValue="true")
class Outbox {
    @PersistenceContext EntityManager db;
    final TransactionTemplate tx;
    final StringRedisTemplate redis;
    final KafkaTemplate<String,String> kafka;
    Outbox(TransactionTemplate tx,StringRedisTemplate redis,KafkaTemplate<String,String> kafka){
        this.tx=tx;this.redis=redis;this.kafka=kafka;
    }

    @Scheduled(fixedDelayString="${events.interval:3000}",initialDelayString="${events.interval:3000}")
    public void publish(){
        var ids=tx.execute(t->db.createQuery("select eventId from PaymentEvent where sent=false and due<=:now order by due",String.class)
            .setParameter("now",Instant.now()).setMaxResults(20).getResultList());
        for(String id:ids){
            String key="payments:lease:"+id, token=UUID.randomUUID().toString();
            if(!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key,token,Duration.ofSeconds(25))))continue;
            try{
                tx.executeWithoutResult(t->{
                    var e=db.find(PaymentEvent.class,id,LockModeType.PESSIMISTIC_WRITE);
                    if(e.sent || e.due.isAfter(Instant.now()))return;
                    try{
                        kafka.send(e.attempts>=3?"payments.dlt":"payments",id,e.payload).get(15,TimeUnit.SECONDS);
                        e.sent=true;
                    }catch(InterruptedException ex){
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(ex);
                    }catch(Exception ex){
                        e.attempts++;
                        e.due=Instant.now().plusSeconds(1L<<Math.min(8,e.attempts));
                        org.slf4j.LoggerFactory.getLogger(Outbox.class).warn("Delivery deferred for {}",id,ex);
                    }
                });
            }finally{
                redis.execute(new DefaultRedisScript<>("if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end",Long.class),List.of(key),token);
            }
        }
    }
}
