package canteen.model;

/**
 * Abstract Decorator base class for adding optional modifiers (e.g., extra cheese, large size)
 * dynamically to any Orderable item without modifying MenuItem classes.
 */
public abstract class AddOnDecorator implements Orderable {
    protected final Orderable wrapped;

    protected AddOnDecorator(Orderable wrapped) {
        this.wrapped = wrapped;
    }

    @Override
    public MenuItem getBaseItem() {
        return wrapped.getBaseItem();
    }

    @Override
    public int getPrepSeconds() {
        return wrapped.getPrepSeconds();
    }

    @Override
    public String toString() {
        return String.format("%s - AED %.2f", getDescription(), getPrice());
    }
}
