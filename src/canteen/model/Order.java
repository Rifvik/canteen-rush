package canteen.model;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Represents a customer order moving through the canteen kitchen pipeline.
 */
public class Order {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final int id;
    private final String customerName;
    private final List<Orderable> items;
    private final String timestamp;
    private volatile OrderStatus status;
    private volatile String assignedCook;

    public Order(int id, String customerName, List<Orderable> items) {
        this.id = id;
        this.customerName = customerName;
        // Defensive copy so clearing the caller's cart does not mutate this Order.
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
        this.timestamp = LocalTime.now().format(TIME_FMT);
        this.status = OrderStatus.PLACED;
    }

    public int getId() {
        return id;
    }

    public String getCustomerName() {
        return customerName;
    }

    public List<Orderable> getItems() {
        return items;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public String getAssignedCook() {
        return assignedCook;
    }

    public void setAssignedCook(String assignedCook) {
        this.assignedCook = assignedCook;
    }

    public double getTotal() {
        double sum = 0.0;
        for (Orderable item : items) {
            sum += item.getPrice();
        }
        return sum;
    }

    /**
     * Preparation time is determined by the slowest item in the order (parallel prep).
     */
    public int getPrepSeconds() {
        int maxPrep = 0;
        for (Orderable item : items) {
            if (item.getPrepSeconds() > maxPrep) {
                maxPrep = item.getPrepSeconds();
            }
        }
        return maxPrep;
    }

    public String formatReceipt() {
        StringBuilder sb = new StringBuilder();
        sb.append("========================================\n");
        sb.append("          CANTEEN RUSH RECEIPT          \n");
        sb.append("========================================\n");
        sb.append("Order #: ").append(id).append('\n');
        sb.append("Name:    ").append(customerName).append('\n');
        sb.append("Time:    ").append(timestamp).append('\n');
        sb.append("----------------------------------------\n");
        for (Orderable item : items) {
            sb.append(String.format("%-28s AED %6.2f%n", item.getDescription(), item.getPrice()));
        }
        sb.append("----------------------------------------\n");
        sb.append(String.format("%-28s AED %6.2f%n", "TOTAL", getTotal()));
        sb.append("========================================\n");
        return sb.toString();
    }

    public String formatHistoryLine() {
        return String.format("#%d %-10s AED %6.2f  %s  (%s)",
                id, customerName, getTotal(), timestamp,
                assignedCook != null ? assignedCook : "Kitchen");
    }

    public String toCsvRow() {
        StringBuilder itemSummary = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) itemSummary.append(" | ");
            itemSummary.append(items.get(i).getDescription().replace(",", ";"));
        }
        String safeName = customerName.replace(",", " ");
        String cook = assignedCook != null ? assignedCook : "Kitchen";
        return String.format("%d,%s,%.2f,%s,%s,%s",
                id, safeName, getTotal(), timestamp, cook, itemSummary);
    }
}
