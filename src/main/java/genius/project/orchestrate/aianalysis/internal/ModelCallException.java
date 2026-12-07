package genius.project.orchestrate.aianalysis.internal;

class ModelCallException extends RuntimeException {

    ModelCallException(Throwable cause) {
        super("Model call failed: " + cause.getMessage(), cause);
    }
}
