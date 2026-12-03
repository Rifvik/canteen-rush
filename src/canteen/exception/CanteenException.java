package canteen.exception;

/**
 * Base checked exception for all Canteen Rush domain errors.
 */
public class CanteenException extends Exception {
    public CanteenException(String message) {
        super(message);
    }

    public CanteenException(String message, Throwable cause) {
        super(message, cause);
    }
}
