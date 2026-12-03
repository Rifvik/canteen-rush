package canteen.model;

/**
 * Lifecycle states of a canteen order (State Machine: PLACED -> PREPARING -> READY).
 */
public enum OrderStatus {
    PLACED,
    PREPARING,
    READY
}
