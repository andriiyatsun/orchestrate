package genius.project.orchestrate.aianalysis.exception;

/**
 * Модель повернула відповідь, яка десеріалізувалась, але порушує обмеження схеми результату.
 */
public class InvalidModelResponseException extends RuntimeException {

    public InvalidModelResponseException(String message) {
        super(message);
    }
}
