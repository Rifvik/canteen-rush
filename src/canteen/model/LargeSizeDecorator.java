package canteen.model;

/**
 * Concrete Decorator upgrading an order item to large size (+AED 4.00).
 */
public class LargeSizeDecorator extends AddOnDecorator {
    public static final double SURCHARGE = 4.00;

    public LargeSizeDecorator(Orderable wrapped) {
        super(wrapped);
    }

    @Override
    public String getDescription() {
        return wrapped.getDescription() + ", large";
    }

    @Override
    public double getPrice() {
        return wrapped.getPrice() + SURCHARGE;
    }
}
