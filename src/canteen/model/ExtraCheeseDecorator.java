package canteen.model;

/**
 * Concrete Decorator adding extra cheese (+AED 3.00).
 */
public class ExtraCheeseDecorator extends AddOnDecorator {
    public static final double SURCHARGE = 3.00;

    public ExtraCheeseDecorator(Orderable wrapped) {
        super(wrapped);
    }

    @Override
    public String getDescription() {
        return wrapped.getDescription() + ", extra cheese";
    }

    @Override
    public double getPrice() {
        return wrapped.getPrice() + SURCHARGE;
    }
}
