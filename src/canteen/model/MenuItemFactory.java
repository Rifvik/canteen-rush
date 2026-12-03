package canteen.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Factory Method Pattern (CSF213 Week 14): centralizes creation of concrete MenuItem
 * subclasses (FoodItem, BeverageItem, DessertItem) so callers depend only on MenuItem.
 */
public final class MenuItemFactory {
    private MenuItemFactory() {
    }

    public static MenuItem createItem(
            String category, String id, String name, double basePrice,
            int prepSeconds, int initialStock, boolean flag) {
        if (category == null) {
            throw new IllegalArgumentException("Menu item category cannot be null.");
        }
        switch (category.trim().toLowerCase()) {
            case "food":
                return new FoodItem(id, name, basePrice, prepSeconds, initialStock, flag);
            case "beverage":
                return new BeverageItem(id, name, basePrice, prepSeconds, initialStock, flag);
            case "dessert":
                return new DessertItem(id, name, basePrice, prepSeconds, initialStock, flag);
            default:
                throw new IllegalArgumentException("Unknown menu category: " + category);
        }
    }

    public static List<MenuItem> createDefaultMenu() {
        List<MenuItem> items = new ArrayList<>();
        items.add(createItem("food", "F1", "Chicken Burger", 18.00, 480, 20, false));
        items.add(createItem("food", "F2", "Veg Burger", 15.00, 420, 20, true));
        items.add(createItem("food", "F3", "Paneer Wrap", 16.00, 360, 18, true));
        items.add(createItem("beverage", "B1", "Iced Tea", 8.00, 120, 50, true));
        items.add(createItem("beverage", "B2", "Mango Smoothie", 12.00, 180, 25, true));
        items.add(createItem("dessert", "D1", "Chocolate Brownie", 10.00, 180, 15, true));
        Collections.sort(items);
        return items;
    }
}
