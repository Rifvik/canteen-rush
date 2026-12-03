package canteen.model;

/**
 * Concrete Component in the Decorator Pattern wrapping a base MenuItem.
 */
public class BaseOrderLine implements Orderable {
    private final MenuItem item;

    public BaseOrderLine(MenuItem item) {
        this.item = item;
    }

    @Override
    public String getDescription() {
        return item.getName();
    }

    @Override
    public double getPrice() {
        return item.getBasePrice();
    }

    @Override
    public MenuItem getBaseItem() {
        return item;
    }

    @Override
    public int getPrepSeconds() {
        return item.getPrepSeconds();
    }

    @Override
    public String toString() {
        return String.format("%s - AED %.2f", getDescription(), getPrice());
    }
}
