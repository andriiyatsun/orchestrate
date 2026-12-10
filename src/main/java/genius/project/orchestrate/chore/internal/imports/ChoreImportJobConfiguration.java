package genius.project.orchestrate.chore.internal.imports;

import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.dto.ChoreCreateRequest;
import genius.project.orchestrate.chore.dto.ChoreImportReport.SkippedRow;
import genius.project.orchestrate.common.batch.BatchReportListener;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.listener.SkipListener;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.batch.infrastructure.item.file.FlatFileItemReader;
import org.springframework.batch.infrastructure.item.file.FlatFileParseException;
import org.springframework.batch.infrastructure.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.batch.infrastructure.item.file.separator.DefaultRecordSeparatorPolicy;
import org.springframework.batch.infrastructure.item.file.transform.DelimitedLineTokenizer;
import org.springframework.batch.infrastructure.item.file.transform.FieldSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Configuration(proxyBeanMethods = false)
class ChoreImportJobConfiguration {

    static final String JOB_NAME = "choreImportJob";
    static final String IMPORT_ID_PARAMETER = "importId";
    static final String HOUSEHOLD_PARAMETER = "householdId";
    static final String FILE_PARAMETER = "file";
    static final String HEADER = "name,description,recurrenceDays,requiresConfirmation";
    static final int SKIP_LIMIT = 100;

    private static final int CHUNK_SIZE = 20;

    @Bean
    Job choreImportJob(JobRepository jobRepository, Step importChoresStep, BatchReportListener reportListener) {
        return new JobBuilder(JOB_NAME, jobRepository)
                .listener(reportListener)
                .preventRestart()
                .start(importChoresStep)
                .build();
    }

    @Bean
    Step importChoresStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                          FlatFileItemReader<ChoreRow> choreRowReader, ChoreRowProcessor processor,
                          ItemWriter<ImportedChore> importedChoreWriter,
                          SkipListener<ChoreRow, ImportedChore> choreSkipListener) {
        return new StepBuilder("importChores", jobRepository)
                .<ChoreRow, ImportedChore>chunk(CHUNK_SIZE)
                .transactionManager(transactionManager)
                .reader(choreRowReader)
                .processor(processor)
                .writer(importedChoreWriter)
                .faultTolerant()
                .skip(FlatFileParseException.class, RejectedRowException.class)
                .skipLimit(SKIP_LIMIT)
                .skipListener(choreSkipListener)
                .build();
    }

    @Bean
    @StepScope
    FlatFileItemReader<ChoreRow> choreRowReader(@Value("#{jobParameters['file']}") String file) {
        DelimitedLineTokenizer tokenizer = new DelimitedLineTokenizer();
        tokenizer.setNames(HEADER.split(","));
        return new FlatFileItemReaderBuilder<ChoreRow>()
                .name("choreRowReader")
                .resource(new FileSystemResource(file))
                .encoding(StandardCharsets.UTF_8.name())
                .linesToSkip(1)
                .recordSeparatorPolicy(new DefaultRecordSeparatorPolicy())
                .lineMapper((line, number) -> {
                    FieldSet fields = tokenizer.tokenize(line);
                    return new ChoreRow(number, fields.readRawString(0), fields.readRawString(1),
                            fields.readRawString(2), fields.readRawString(3));
                })
                .build();
    }

    @Bean
    @StepScope
    ItemWriter<ImportedChore> importedChoreWriter(ChoreLifecycleService choreLifecycleService,
                                                  @Value("#{jobParameters['householdId']}") String householdId) {
        UUID household = UUID.fromString(householdId);
        return chunk -> chunk.getItems().forEach(item -> {
            ChoreCreateRequest request = item.request();
            choreLifecycleService.createChore(household, request.name(), request.description(),
                    request.recurrenceDays(), request.requiresConfirmation(), request.difficulty());
        });
    }

    @Bean
    @StepScope
    SkipListener<ChoreRow, ImportedChore> choreSkipListener(SkippedRowLog skippedRows,
                                                            @Value("#{jobParameters['importId']}") String importId) {
        return new SkipListener<>() {
            @Override
            public void onSkipInRead(Throwable failure) {
                int line = failure instanceof FlatFileParseException parse ? parse.getLineNumber() : 0;
                skippedRows.add(importId, new SkippedRow(line, "the row does not have four CSV fields"));
            }

            @Override
            public void onSkipInProcess(ChoreRow row, Throwable failure) {
                skippedRows.add(importId, new SkippedRow(row.line(), failure.getMessage()));
            }
        };
    }
}
