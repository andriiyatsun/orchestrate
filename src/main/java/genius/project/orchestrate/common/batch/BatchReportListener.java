package genius.project.orchestrate.common.batch;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.listener.JobExecutionListener;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class BatchReportListener implements JobExecutionListener {

    public static final String JOBS_METRIC = "orchestrate.batch.jobs";
    public static final String ITEMS_METRIC = "orchestrate.batch.items";

    private static final Logger log = LoggerFactory.getLogger(BatchReportListener.class);

    private final MeterRegistry meterRegistry;

    public BatchReportListener(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void afterJob(JobExecution execution) {
        String job = execution.getJobInstance().getJobName();
        String status = execution.getStatus().name().toLowerCase(Locale.ROOT);
        meterRegistry.counter(JOBS_METRIC, "job", job, "status", status).increment();
        for (StepExecution step : execution.getStepExecutions()) {
            count(job, step.getStepName(), "read", step.getReadCount());
            count(job, step.getStepName(), "written", step.getWriteCount());
            count(job, step.getStepName(), "skipped", step.getSkipCount());
            log.info("Batch step finished: job={}, step={}, status={}, read={}, written={}, skipped={}",
                    job, step.getStepName(), step.getStatus(), step.getReadCount(), step.getWriteCount(),
                    step.getSkipCount());
        }
        log.info("Batch job finished: job={}, status={}", job, status);
    }

    private void count(String job, String step, String type, long amount) {
        meterRegistry.counter(ITEMS_METRIC, "job", job, "step", step, "type", type).increment(amount);
    }
}
