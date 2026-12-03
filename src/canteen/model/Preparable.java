package canteen.model;

/**
 * Interface defining the contract for any item that can be prepared in the canteen kitchen.
 */
public interface Preparable {
    String getCategory();
    int getPrepSeconds();
    double getBasePrice();
    String getPrepNote();
}
