package genius.project.orchestrate.chore.internal.imports;

class RejectedRowException extends RuntimeException {

    private final int line;

    RejectedRowException(int line, String reason) {
        super(reason);
        this.line = line;
    }

    int line() {
        return line;
    }
}
