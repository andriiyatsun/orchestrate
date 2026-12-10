package genius.project.orchestrate.common.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Локальна задача планувальника: пише в лог діагностику поточного інстансу (порт, pid, хост, uptime, пам'ять,
 * потоки). Без ShedLock: кожен інстанс має писати власний рядок, за ним видно, що задача працює на всіх вузлах.
 */
@Component
@ConditionalOnProperty(name = "orchestrate.scheduling.demo.enabled", havingValue = "true", matchIfMissing = true)
public class InstanceDiagnosticsJob {

    private static final Logger log = LoggerFactory.getLogger(InstanceDiagnosticsJob.class);
    private static final long MB = 1024L * 1024L;

    private final String port;

    public InstanceDiagnosticsJob(@Value("${server.port:8080}") String port) {
        this.port = port;
    }

    @Scheduled(initialDelayString = "${orchestrate.scheduling.instance-diagnostics.initial-delay:PT5S}",
            fixedDelayString = "${orchestrate.scheduling.instance-diagnostics.interval:PT1M}")
    public void logInstanceDiagnostics() {
        if (log.isInfoEnabled()) {
            log.info(describe());
        }
    }

    String describe() {
        Runtime runtime = Runtime.getRuntime();
        long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / MB;
        long maxMb = runtime.maxMemory() / MB;
        return "Instance diagnostics: port=%s, host=%s, pid=%d, uptimeSeconds=%d, heapUsedMb=%d, heapMaxMb=%d, liveThreads=%d"
                .formatted(
                        port,
                        hostName(),
                        ProcessHandle.current().pid(),
                        ManagementFactory.getRuntimeMXBean().getUptime() / 1000,
                        usedMb,
                        maxMb,
                        ManagementFactory.getThreadMXBean().getThreadCount());
    }

    private static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException _) {
            return "unknown";
        }
    }
}
