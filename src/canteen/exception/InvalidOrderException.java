package canteen.exception;

/**
 * Thrown when an order violates validation preconditions (e.g., empty cart or missing customer name).
 */
public class InvalidOrderException extends CanteenException {
    public InvalidOrderException(String message) {
        super(message);
    }
}
