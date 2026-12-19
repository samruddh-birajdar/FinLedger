package demo;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.web.server.ResponseStatusException;
class DeskTest {
    Desk desk=new Desk();
    Desk.Command add=new Desk.Command("NEW","Test",42,"create","");
    @Test void concurrentRetries(){
        java.util.stream.IntStream.range(0,50).parallel().forEach(i->desk.apply(add));
        assertEquals(7,desk.list().size());
        assertThrows(ResponseStatusException.class,()->desk.apply(new Desk.Command("NEW","Test",43,"create","")));
    }
    @Test void rejectNegative(){
        assertThrows(ResponseStatusException.class,()->desk.apply(new Desk.Command("X","Test",-1,"create","")));
    }
    @Test void workflow(){
        desk.apply(add);
        desk.apply(new Desk.Command("NEW","Test",41,"match",""));
        assertEquals("Mismatch",desk.list().getFirst().status());
        desk.apply(new Desk.Command("NEW","Test",42,"match",""));
        assertEquals("Matched",desk.list().getFirst().status());
    }
}
