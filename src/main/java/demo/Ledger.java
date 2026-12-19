package demo;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.hibernate.annotations.Immutable;

@Entity
class Wallet {
    @Id String id;
    long balance;
    protected Wallet(){}
    Wallet(UUID ws,String account,long balance){id=ws+":"+account;this.balance=balance;}
}
@Entity @Immutable
class Posting {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long pk;
    UUID workspace;
    String ref,account;
    long delta;
    protected Posting(){}
    Posting(UUID ws,String ref,String account,long delta){
        workspace=ws;this.ref=ref;this.account=account;this.delta=delta;
    }
}
@Entity
class PaymentEvent {
    @Id String eventId;
    String payload;
    int attempts;
    boolean sent;
    Instant due=Instant.now();
    protected PaymentEvent(){}
    PaymentEvent(UUID ws,Command c){
        eventId=ws+":"+c.id();
        payload=c.id()+","+c.amount();
    }
}

@Service
@Transactional
public class Ledger extends BaseDesk {
    public void initialize(UUID ws){
        if(db.find(Workspace.class,ws)!=null)return;
        seed(ws);
        db.persist(new Wallet(ws,"operating",10000000));
        db.persist(new Wallet(ws,"settlement",0));
    }

    public List<Entry> entries(UUID ws){return list(ws);}

    public List<Entry> apply(UUID ws,Command c){
        if("match".equals(c.action())) reconcile(ws,c.id(),c.amount());
        else {
            check("create".equals(c.action()));
            // Fixed lock order. Retries see the winning transaction after it commits.
            var source=wallet(ws,"operating");
            var dest=wallet(ws,"settlement");
            var old=lookup(ws,c.id());
            if(old!=null){
                check(old.title.equals(c.title()) && old.amount==c.amount());
                return list(ws);
            }
            check(c.amount()<=source.balance);
            create(ws,c,"Pending");
            source.balance-=c.amount();
            dest.balance+=c.amount();
            db.persist(new Posting(ws,c.id(),"operating",-c.amount()));
            db.persist(new Posting(ws,c.id(),"settlement",c.amount()));
            db.persist(new PaymentEvent(ws,c));
        }
        return list(ws);
    }
    private Wallet wallet(UUID ws,String account){
        var w=db.find(Wallet.class,ws+":"+account,LockModeType.PESSIMISTIC_WRITE);
        check(w!=null);
        return w;
    }
    public void reconcile(UUID ws,String ref,int amount){
        var old=lookup(ws,ref);
        check(old!=null && amount>0 && amount<=10000000);
        old.status=amount==old.amount?"Matched":"Mismatch";
        old.note="Reported INR "+amount;
    }
    record Line(String reference,String account,long delta){}
    record Statement(long operating,long settlement,List<Line> postings){}
    public Statement statement(UUID ws){
        var a=wallet(ws,"operating");
        var b=wallet(ws,"settlement");
        var lines=db.createQuery("from Posting where workspace=:w order by pk",Posting.class)
            .setParameter("w",ws).getResultStream().map(p->new Line(p.ref,p.account,p.delta)).toList();
        return new Statement(a.balance,b.balance,lines);
    }
}
