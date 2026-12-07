package genius.project.orchestrate.chore.internal.imports;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.chore.ChoreImportService;
import genius.project.orchestrate.chore.dto.ChoreImportReport;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.RequirePermission;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.InvalidJobParametersException;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.launch.JobRestartException;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@Service
class BatchChoreImportService implements ChoreImportService {

    private static final char BYTE_ORDER_MARK = '\uFEFF';

    private final JobOperator jobOperator;
    private final Job choreImportJob;
    private final SkippedRowLog skippedRows;
    private final Path directory;

    BatchChoreImportService(JobOperator jobOperator, Job choreImportJob, SkippedRowLog skippedRows,
                            @Value("${orchestrate.batch.directory}") Path directory) {
        this.jobOperator = jobOperator;
        this.choreImportJob = choreImportJob;
        this.skippedRows = skippedRows;
        this.directory = directory;
    }

    @Override
    @RequirePermission(MembershipPermission.MANAGE_CHORES)
    @AuditAction(action = "IMPORT_CHORES", logParameters = false,
            details = "'householdId=' + #householdId + ', sizeBytes=' + (#content == null ? 0 : #content.length)")
    public ChoreImportReport importChores(UUID householdId, byte[] content) {
        requireExpectedHeader(content);
        String importId = UUID.randomUUID().toString();
        Path file = store(importId, content);
        try {
            JobParameters parameters = new JobParametersBuilder()
                    .addString(ChoreImportJobConfiguration.IMPORT_ID_PARAMETER, importId)
                    .addString(ChoreImportJobConfiguration.HOUSEHOLD_PARAMETER, householdId.toString(), false)
                    .addString(ChoreImportJobConfiguration.FILE_PARAMETER, file.toAbsolutePath().toString(), false)
                    .toJobParameters();
            return report(run(parameters), importId);
        } finally {
            skippedRows.take(importId);
            delete(file);
        }
    }

    private static void requireExpectedHeader(byte[] content) {
        if (content == null || content.length == 0) {
            throw new ValidationException("EMPTY_FILE", "The uploaded file is empty");
        }
        String header = new String(content, StandardCharsets.UTF_8).lines().findFirst().orElse("");
        if (!header.isEmpty() && header.charAt(0) == BYTE_ORDER_MARK) {
            header = header.substring(1);
        }
        if (!header.strip().equals(ChoreImportJobConfiguration.HEADER)) {
            throw new ValidationException("INVALID_IMPORT_HEADER",
                    "The first line must be: " + ChoreImportJobConfiguration.HEADER);
        }
    }

    private Path store(String importId, byte[] content) {
        try {
            Path target = Files.createDirectories(directory.resolve("import")).resolve(importId + ".csv");
            return Files.write(target, content);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not store the imported file", ex);
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete the imported file", ex);
        }
    }

    private JobExecution run(JobParameters parameters) {
        try {
            return jobOperator.start(choreImportJob, parameters);
        } catch (JobExecutionAlreadyRunningException | JobInstanceAlreadyCompleteException
                 | InvalidJobParametersException | JobRestartException ex) {
            throw new IllegalStateException("The chore import job could not be started", ex);
        }
    }

    private ChoreImportReport report(JobExecution execution, String importId) {
        long read = 0;
        long imported = 0;
        long skipped = 0;
        for (StepExecution step : execution.getStepExecutions()) {
            read += step.getReadCount() + step.getReadSkipCount();
            imported += step.getWriteCount();
            skipped += step.getSkipCount();
        }
        return new ChoreImportReport(execution.getStatus().name(), read, imported, skipped,
                skippedRows.take(importId));
    }
}
