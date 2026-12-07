package genius.project.orchestrate.aianalysis.internal;

import java.time.Duration;

class ModelCallTimeoutException extends RuntimeException {

    ModelCallTimeoutException(Duration limit) {
        super("Model did not answer within " + limit);
    }
}
