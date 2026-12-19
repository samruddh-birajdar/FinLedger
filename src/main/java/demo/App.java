package demo;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.annotation.SessionScope;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;

@SpringBootApplication
public class App {
    public static void main(String[] args){ SpringApplication.run(App.class,args); }
}

@RestController
@SessionScope
@RequestMapping("/api")
class Desk {
    record Entry(String id,String title,int amount,String status,String note){}
    record Command(String id,String title,int amount,String action,String note){}
    private final List<Entry> rows = new ArrayList<>(List.of(
        new Entry("TX-1086","Atlas Logistics",24500,"Pending",""),
        new Entry("TX-1085","Cedar Trading",8800,"Mismatch","Reported INR 8400"),
        new Entry("TX-1084","Orbit Energy",13000,"Matched","Amount verified"),
        new Entry("TX-1083","Harbour Retail",5200,"Matched","Amount verified"),
        new Entry("TX-1082","Summit Textiles",750,"Pending",""),
        new Entry("TX-1081","Pioneer Labs",41200,"Matched","Amount verified")
    ));
    @GetMapping
    public synchronized List<Entry> list(){ return List.copyOf(rows); }

    void check(boolean ok){
        if(!ok) throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid operation");
    }

    @PostMapping
    public synchronized List<Entry> apply(@RequestBody Command c){
        check(c.id()!=null && c.id().matches("[A-Z0-9-]{1,30}"));
        var old = rows.stream().filter(e->e.id().equals(c.id())).findFirst().orElse(null);
        if("create".equals(c.action())){
            check(c.title()!=null && !c.title().isBlank() && c.title().length()<=60);
            check(c.amount()>0 && c.amount()<=10000000);
            if(old!=null){
                check(old.amount()==c.amount() && old.title().equals(c.title()));
                return list();
            }
            check(rows.size()<200);
            rows.addFirst(new Entry(c.id(),c.title(),c.amount(),"Pending",""));
        } else {
            check(old!=null);
            check("match".equals(c.action()) && c.amount()>0 && c.amount()<=10000000);
            boolean same = c.amount()==old.amount();
            rows.set(rows.indexOf(old),new Entry(old.id(),old.title(),old.amount(),
                same?"Matched":"Mismatch","Reported INR "+c.amount()));
        }
        return list();
    }
}
