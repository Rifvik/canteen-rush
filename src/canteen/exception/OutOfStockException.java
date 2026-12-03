package canteen.exception;

/**
 * Thrown when a requested menu item does not have enough stock remaining.
 */
public class OutOfStockException extends CanteenException {
    private final String itemName;
    private final int availableStock;

    public OutOfStockException(String itemName, int availableStock) {
        super(itemName + " is out of stock (available: " + availableStock + ").");
        this.itemName = itemName;
        this.availableStock = availableStock;
    }

    public String getItemName() {
        return itemName;
    }

    public int getAvailableStock() {
        return availableStock;
    }
}
