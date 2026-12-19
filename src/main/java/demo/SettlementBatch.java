package demo;

import java.util.*;
import org.springframework.batch.core.*;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.PlatformTransactionManager;
import java.nio.charset.StandardCharsets;

@Configuration
class SettlementBatch {
    record Row(UUID workspace,String ref,int amount){}
    @Bean @StepScope
    FlatFileItemReader<Row> reader(@Value("#{jobParameters['csv']}") String csv,
                                   @Value("#{jobParameters['workspace']}") String ws){
        return new FlatFileItemReaderBuilder<Row>().name("settlements").linesToSkip(1)
            .resource(new ByteArrayResource(csv.getBytes(StandardCharsets.UTF_8)))
            .lineMapper((line,n)->{
                var parts=line.split(",");
                return new Row(UUID.fromString(ws),parts[0],Integer.parseInt(parts[1]));
            }).build();
    }
    @Bean Job settlements(JobRepository repo,PlatformTransactionManager tx,
                          FlatFileItemReader<Row> reader,Ledger ledger){
        var step=new StepBuilder("compare",repo).<Row,Row>chunk(10,tx).reader(reader)
            .writer(chunk->{for(var row:chunk)ledger.reconcile(row.workspace,row.ref,row.amount);})
            .build();
        return new JobBuilder("settlements",repo).start(step).build();
    }
}
