package genius.project.orchestrate.common.scheduling;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class InstanceDiagnosticsJobTest {

    @Test
    @DisplayName("describe: містить порт, pid, пам'ять і кількість потоків")
    void describe_ShouldContainInstanceDetails() {
        var job = new InstanceDiagnosticsJob("8082");

        String message = job.describe();

        assertThat(message)
                .contains("port=8082")
                .contains("pid=" + ProcessHandle.current().pid())
                .contains("heapUsedMb=")
                .contains("heapMaxMb=")
                .contains("liveThreads=");
    }

    @Test
    @DisplayName("logInstanceDiagnostics: виконується без винятків")
    void logInstanceDiagnostics_ShouldNotThrow() {
        var job = new InstanceDiagnosticsJob("8080");

        assertThatCode(job::logInstanceDiagnostics).doesNotThrowAnyException();
    }
}
