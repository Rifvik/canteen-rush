package canteen.model;

/**
 * Component interface for the Decorator Pattern representing a customizable order line item.
 */
public interface Orderable {
    String getDescription();
    double getPrice();
    MenuItem getBaseItem();
    int getPrepSeconds();
}
