package genius.project.orchestrate.audit.internal;

import genius.project.orchestrate.common.batch.BatchReportListener;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.batch.infrastructure.item.database.JdbcCursorItemReader;
import org.springframework.batch.infrastructure.item.database.builder.JdbcCursorItemReaderBuilder;
import org.springframework.batch.infrastructure.item.file.FlatFileItemReader;
import org.springframework.batch.infrastructure.item.file.FlatFileItemWriter;
import org.springframework.batch.infrastructure.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.batch.infrastructure.item.file.builder.FlatFileItemWriterBuilder;
import org.springframework.batch.infrastructure.item.file.separator.DefaultRecordSeparatorPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

@Configuration(proxyBeanMethods = false)
class AuditExportJobConfiguration {

    static final String JOB_NAME = "auditExportJob";
    static final String BEFORE_PARAMETER = "before";
    static final String FILE_PARAMETER = "file";
    static final String EXPORT_STEP = "exportAuditLog";
    static final String PURGE_STEP = "purgeExportedAuditLog";
    static final String HEADER = "id,occurred_at,user_id,action,method_name,arguments,result,success,"
            + "error_type,error_message,duration_ms";

    private static final int CHUNK_SIZE = 500;

    @Bean
    Job auditExportJob(JobRepository jobRepository, Step exportAuditLogStep, Step purgeExportedAuditLogStep,
                       BatchReportListener reportListener) {
        return new JobBuilder(JOB_NAME, jobRepository)
                .listener(reportListener)
                .start(exportAuditLogStep)
                .next(purgeExportedAuditLogStep)
                .build();
    }

    @Bean
    Step exportAuditLogStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                            JdbcCursorItemReader<String[]> auditLogReader,
                            FlatFileItemWriter<String[]> auditCsvWriter) {
        return new StepBuilder(EXPORT_STEP, jobRepository)
                .<String[], String[]>chunk(CHUNK_SIZE)
                .transactionManager(transactionManager)
                .reader(auditLogReader)
                .writer(auditCsvWriter)
                .build();
    }

    @Bean
    Step purgeExportedAuditLogStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                                   FlatFileItemReader<UUID> exportedIdReader, ItemWriter<UUID> auditLogDeleter) {
        return new StepBuilder(PURGE_STEP, jobRepository)
                .<UUID, UUID>chunk(CHUNK_SIZE)
                .transactionManager(transactionManager)
                .reader(exportedIdReader)
                .writer(auditLogDeleter)
                .build();
    }

    @Bean
    @StepScope
    JdbcCursorItemReader<String[]> auditLogReader(DataSource dataSource,
                                                  @Value("#{jobParameters['before']}") String before) {
        return new JdbcCursorItemReaderBuilder<String[]>()
                .name("auditLogReader")
                .dataSource(dataSource)
                .fetchSize(CHUNK_SIZE)
                .sql("select " + HEADER + " from audit_log where occurred_at < ? order by occurred_at, id")
                .queryArguments(OffsetDateTime.ofInstant(Instant.parse(before), ZoneOffset.UTC))
                .rowMapper((row, number) -> {
                    String[] values = new String[row.getMetaData().getColumnCount()];
                    for (int column = 0; column < values.length; column++) {
                        values[column] = row.getString(column + 1);
                    }
                    return values;
                })
                .build();
    }

    @Bean
    @StepScope
    FlatFileItemWriter<String[]> auditCsvWriter(@Value("#{jobParameters['file']}") String file) {
        return new FlatFileItemWriterBuilder<String[]>()
                .name("auditCsvWriter")
                .resource(new FileSystemResource(file))
                .encoding(StandardCharsets.UTF_8.name())
                .shouldDeleteIfExists(true)
                .headerCallback(writer -> writer.write(HEADER))
                .lineAggregator(values -> Arrays.stream(values)
                        .map(AuditExportJobConfiguration::quote)
                        .collect(Collectors.joining(",")))
                .build();
    }

    @Bean
    @StepScope
    FlatFileItemReader<UUID> exportedIdReader(@Value("#{jobParameters['file']}") String file) {
        return new FlatFileItemReaderBuilder<UUID>()
                .name("exportedIdReader")
                .resource(new FileSystemResource(file))
                .encoding(StandardCharsets.UTF_8.name())
                .linesToSkip(1)
                .recordSeparatorPolicy(new DefaultRecordSeparatorPolicy())
                .delimited()
                .includedFields(0)
                .names("id")
                .fieldSetMapper(fields -> UUID.fromString(fields.readString("id")))
                .strict(true)
                .build();
    }

    @Bean
    ItemWriter<UUID> auditLogDeleter(JdbcTemplate jdbcTemplate) {
        return chunk -> jdbcTemplate.batchUpdate("delete from audit_log where id = ?",
                chunk.getItems().stream().map(id -> new Object[]{id}).toList());
    }

    private static String quote(String value) {
        return value == null ? "" : '"' + value.replace("\"", "\"\"") + '"';
    }
}
