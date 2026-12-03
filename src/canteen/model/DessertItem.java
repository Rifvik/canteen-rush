package canteen.model;

/**
 * Concrete MenuItem representing bakery and dessert items.
 */
public class DessertItem extends MenuItem {
    private final boolean servedWarm;

    public DessertItem(String id, String name, double basePrice, int prepSeconds, int initialStock, boolean servedWarm) {
        super(id, name, basePrice, prepSeconds, initialStock);
        this.servedWarm = servedWarm;
    }

    public boolean isServedWarm() {
        return servedWarm;
    }

    @Override
    public String getCategory() {
        return "Dessert";
    }

    @Override
    public String getPrepNote() {
        return servedWarm ? "Warmed before serving" : "Chilled dessert counter";
    }
}
