package demo;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest @AutoConfigureMockMvc
class DeskTest {
    @Autowired Ledger ledger;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    UUID ws=UUID.randomUUID();
    Command payment(String id,int amount){return new Command(id,"Supplier",amount,"create","");}
    @BeforeEach void init(){ledger.initialize(ws);}
    @Test void concurrentRetries() throws Exception{
        try(var pool=Executors.newFixedThreadPool(10)){
            var tasks=IntStream.range(0,50).mapToObj(i->pool.submit(()->ledger.apply(ws,payment("A",42)))).toList();
            for(var task:tasks)task.get();
        }
        var s=ledger.statement(ws);
        assertEquals(2,s.postings().size());
        assertEquals(0,s.postings().stream().mapToLong(Ledger.Line::delta).sum());
        assertEquals(42,s.settlement());
        assertEquals(1,jdbc.queryForObject("select count(*) from payment_event where event_id=?",Integer.class,ws+":A"));
        assertThrows(ResponseStatusException.class,()->ledger.apply(ws,payment("A",43)));
    }
    @Test void preventOverdraft(){
        long successes=IntStream.range(0,8).parallel().filter(i->{
            try{ledger.apply(ws,payment("B"+i,6000000));return true;}
            catch(ResponseStatusException ex){return false;}
        }).count();
        assertEquals(1,successes);
        assertEquals(4000000,ledger.statement(ws).operating());
    }
    @Test void rollback(){
        tx.executeWithoutResult(t->{ledger.apply(ws,payment("FAIL",33));t.setRollbackOnly();});
        assertEquals(10000000,ledger.statement(ws).operating());
        assertTrue(ledger.statement(ws).postings().isEmpty());
        assertEquals(0,jdbc.queryForObject("select count(*) from payment_event where event_id=?",Integer.class,ws+":FAIL"));
    }
    @Test void restart()throws Exception{
        var session=new MockHttpSession();session.setAttribute("workspace",ws);
        String csv="reference,amount\n"+"TX-1086,12\n".repeat(10)+"MISSING,9";
        mvc.perform(post("/api/settlements").session(session).contentType("text/csv").content(csv))
            .andExpect(jsonPath("$.status").value("FAILED"));
        assertEquals("Mismatch",ledger.entries(ws).getFirst().status());
        ledger.apply(ws,payment("MISSING",9));
        mvc.perform(post("/api/settlements").session(session).contentType("text/csv").content(csv))
            .andExpect(jsonPath("$.status").value("COMPLETED")).andExpect(jsonPath("$.written").value(1));
        assertEquals("Matched",ledger.entries(ws).getFirst().status());
    }
    @Test void invalidAndIsolated()throws Exception{
        mvc.perform(post("/api").contentType("application/json").content("{\"id\":\"X\",\"action\":\"create\",\"amount\":-2}"))
            .andExpect(status().isBadRequest());
        ledger.apply(ws,payment("ONLY",7));
        mvc.perform(get("/api")).andExpect(jsonPath("$.length()").value(6));
    }
}
