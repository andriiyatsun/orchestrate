package genius.project.orchestrate.common.config;

import genius.project.orchestrate.common.web.TraceIdFilter;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
class TraceContextTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable task) {
        Map<String, String> captured = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            restore(captured);
            if (MDC.get(TraceIdFilter.MDC_KEY) == null) {
                MDC.put(TraceIdFilter.MDC_KEY, UUID.randomUUID().toString());
            }
            try {
                task.run();
            } finally {
                restore(previous);
            }
        };
    }

    private static void restore(Map<String, String> context) {
        if (context == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }
}
