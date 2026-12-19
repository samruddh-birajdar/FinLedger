package demo;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

record Command(@NotNull @Pattern(regexp="[A-Z0-9-]{1,30}") String id,
               @Size(max=60) String title, @Min(0) @Max(10000000) int amount,
               @NotBlank String action, @Size(max=100) String note) {}

record Entry(String id,String title,int amount,String status,String note) {}

@Entity
@Table(uniqueConstraints=@UniqueConstraint(columnNames={"workspace","ref"}))
class Item {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long pk;
    UUID workspace;
    String ref,title,status,note;
    int amount;
    @Version long revision;
    
    protected Item(){}
    Item(UUID ws,String ref,String title,int amount,String status,String note){
        this.workspace=ws; this.ref=ref; this.title=title;
        this.amount=amount; this.status=status; this.note=note;
    }
    Entry view(){ return new Entry(ref,title,amount,status,note); }
}

@Entity
class Workspace {
    @Id UUID id;
    protected Workspace(){}
    Workspace(UUID id){this.id=id;}
}

abstract class BaseDesk {
    @PersistenceContext EntityManager db;
    static void check(boolean ok){
        if(!ok) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }
    void seed(UUID ws){
        db.persist(new Workspace(ws));
        db.persist(new Item(ws,"TX-1081","Pioneer Labs",41200,"Matched","Amount verified"));
        db.persist(new Item(ws,"TX-1082","Summit Textiles",750,"Pending",""));
        db.persist(new Item(ws,"TX-1083","Harbour Retail",5200,"Matched","Amount verified"));
        db.persist(new Item(ws,"TX-1084","Orbit Energy",13000,"Matched","Amount verified"));
        db.persist(new Item(ws,"TX-1085","Cedar Trading",8800,"Mismatch","Reported INR 8400"));
        db.persist(new Item(ws,"TX-1086","Atlas Logistics",24500,"Pending",""));
    }
    void lock(UUID ws){
        check(db.find(Workspace.class,ws,LockModeType.PESSIMISTIC_WRITE)!=null);
    }
    List<Entry> list(UUID ws){
        return db.createQuery("from Item where workspace=:w order by pk desc",Item.class)
            .setParameter("w",ws).getResultStream().map(Item::view).toList();
    }
    Item lookup(UUID ws,String ref){
        return db.createQuery("from Item where workspace=:w and ref=:r",Item.class)
            .setParameter("w",ws).setParameter("r",ref).setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getResultList().stream().findFirst().orElse(null);
    }
    Item create(UUID ws, Command c, String status){
        check(c.title()!=null && !c.title().isBlank() && c.amount()>0);
        check(db.createQuery("select count(i) from Item i where workspace=:w",Long.class)
            .setParameter("w",ws).getSingleResult()<200);
        var item=new Item(ws,c.id(),c.title(),c.amount(),status,"");
        db.persist(item);
        return item;
    }
}
