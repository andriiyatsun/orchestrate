package genius.project.orchestrate.audit.internal;

import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.audit.AuditExportReport;
import genius.project.orchestrate.audit.AuditExportService;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ValidationException;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
class BatchAuditExportService implements AuditExportService {

    private final JobOperator jobOperator;
    private final Job auditExportJob;
    private final Clock clock;
    private final Path directory;

    BatchAuditExportService(JobOperator jobOperator, Job auditExportJob, Clock clock,
                            @Value("${orchestrate.batch.directory}") Path directory) {
        this.jobOperator = jobOperator;
        this.auditExportJob = auditExportJob;
        this.clock = clock;
        this.directory = directory;
    }

    @Override
    @AuditAction(action = "EXPORT_AUDIT_LOG")
    public AuditExportReport exportAndPurge(Instant before) {
        if (before.isAfter(clock.instant())) {
            throw new ValidationException("EXPORT_BOUNDARY_IN_FUTURE", "The export boundary must be in the past");
        }
        Instant boundary = before.truncatedTo(ChronoUnit.SECONDS);
        Path file = prepareDirectory().resolve("audit-log-before-" + boundary.getEpochSecond() + ".csv");
        JobParameters parameters = new JobParametersBuilder()
                .addString(AuditExportJobConfiguration.BEFORE_PARAMETER, boundary.toString())
                .addString(AuditExportJobConfiguration.FILE_PARAMETER, file.toAbsolutePath().toString(), false)
                .toJobParameters();
        return report(run(parameters), boundary, file);
    }

    private JobExecution run(JobParameters parameters) {
        try {
            return jobOperator.start(auditExportJob, parameters);
        } catch (JobInstanceAlreadyCompleteException ex) {
            throw new BusinessRuleViolationException("AUDIT_EXPORT_ALREADY_DONE",
                    "The audit log has already been exported up to this boundary");
        } catch (JobExecutionAlreadyRunningException ex) {
            throw new BusinessRuleViolationException("AUDIT_EXPORT_RUNNING", "The export is already running");
        } catch (InvalidJobParametersException | JobRestartException ex) {
            throw new IllegalStateException("The audit export job could not be started", ex);
        }
    }

    private Path prepareDirectory() {
        try {
            return Files.createDirectories(directory.resolve("audit"));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not create the audit export directory", ex);
        }
    }

    private static AuditExportReport report(JobExecution execution, Instant boundary, Path file) {
        long read = 0;
        long exported = 0;
        long deleted = 0;
        long skipped = 0;
        for (StepExecution step : execution.getStepExecutions()) {
            skipped += step.getSkipCount();
            if (AuditExportJobConfiguration.EXPORT_STEP.equals(step.getStepName())) {
                read = step.getReadCount();
                exported = step.getWriteCount();
            } else {
                deleted = step.getWriteCount();
            }
        }
        return new AuditExportReport(execution.getStatus().name(), boundary, file.getFileName().toString(),
                read, exported, deleted, skipped);
    }
}
