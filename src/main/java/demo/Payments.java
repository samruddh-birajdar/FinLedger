package demo;

import java.util.*;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.batch.core.*;
import org.springframework.batch.core.launch.JobLauncher;

@RestController
@RequestMapping("/api")
class Payments {
    final Ledger ledger;
    final JobLauncher launcher;
    final Job settlements;
    Payments(Ledger ledger,JobLauncher launcher,Job settlements){
        this.ledger=ledger;this.launcher=launcher;this.settlements=settlements;
    }
    UUID workspace(HttpSession session){
        synchronized(session){
            var id=(UUID)session.getAttribute("workspace");
            if(id==null){
                id=UUID.randomUUID();
                ledger.initialize(id);
                session.setAttribute("workspace",id);
            }
            return id;
        }
    }
    @GetMapping List<Entry> list(HttpSession s){return ledger.entries(workspace(s));}
    @PostMapping List<Entry> apply(HttpSession s,@Valid @RequestBody Command c){
        return ledger.apply(workspace(s),c);
    }
    @GetMapping("/ledger") Ledger.Statement statement(HttpSession s){return ledger.statement(workspace(s));}

    @PostMapping(value="/settlements",consumes="text/csv")
    Map<String,Object> upload(HttpSession s,@RequestBody String csv) throws Exception{
        var rows=csv.lines().toList();
        if(csv.length()>2000 || rows.size()<2 || !rows.getFirst().equals("reference,amount")
            || rows.stream().skip(1).anyMatch(l->!l.matches("[A-Z0-9-]{1,30},[1-9][0-9]{0,7}")))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var params=new JobParametersBuilder().addString("workspace",workspace(s).toString())
            .addString("csv",csv).toJobParameters();
        try{
            var run=launcher.run(settlements,params);
            return Map.of("id",run.getId(),"status",run.getStatus(),"written",
                run.getStepExecutions().stream().mapToLong(StepExecution::getWriteCount).sum());
        }catch(org.springframework.batch.core.repository.JobInstanceAlreadyCompleteException e){
            return Map.of("status","ALREADY_COMPLETED");
        }
    }
}
