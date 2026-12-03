package canteen.service;

import canteen.model.MenuItem;
import canteen.model.Order;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Handles persistent storage of order history, inventory levels, and customer receipts
 * using Java File I/O (File, FileReader, BufferedReader, FileWriter, BufferedWriter).
 */
public class FileStorageManager {
    private final File dataDir;
    private final File receiptsDir;
    private final File historyFile;
    private final File inventoryFile;

    public FileStorageManager(String baseDirPath) {
        this.dataDir = new File(baseDirPath);
        this.receiptsDir = new File(dataDir, "receipts");
        this.historyFile = new File(dataDir, "order_history.csv");
        this.inventoryFile = new File(dataDir, "inventory.csv");
        ensureDirectories();
    }

    private void ensureDirectories() {
        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }
        if (!receiptsDir.exists()) {
            receiptsDir.mkdirs();
        }
    }

    public File getHistoryFile() {
        return historyFile;
    }

    /**
     * Appends a completed order as a CSV row in data/order_history.csv.
     */
    public synchronized void appendOrderHistory(Order order) throws IOException {
        ensureDirectories();
        boolean writeHeader = !historyFile.exists() || historyFile.length() == 0;
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(historyFile, true))) {
            if (writeHeader) {
                writer.write("OrderID,Customer,TotalAED,Time,Cook,Items");
                writer.newLine();
            }
            writer.write(order.toCsvRow());
            writer.newLine();
        }
    }

    /**
     * Loads previously persisted order history lines and returns formatted display strings
     * (most recent first), along with the highest recorded order ID.
     */
    public synchronized HistoryLoadResult loadOrderHistory() throws IOException {
        List<String> lines = new ArrayList<>();
        int maxOrderId = 1000;
        double historicalSales = 0.0;

        if (!historyFile.exists()) {
            return new HistoryLoadResult(lines, maxOrderId, historicalSales);
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(historyFile))) {
            String row = reader.readLine(); // skip header
            while ((row = reader.readLine()) != null) {
                if (row.trim().isEmpty()) {
                    continue;
                }
                String[] parts = row.split(",", 6);
                if (parts.length >= 5) {
                    try {
                        int id = Integer.parseInt(parts[0].trim());
                        String name = parts[1].trim();
                        double total = Double.parseDouble(parts[2].trim());
                        String time = parts[3].trim();
                        String cook = parts[4].trim();
                        if (id > maxOrderId) {
                            maxOrderId = id;
                        }
                        historicalSales += total;
                        lines.add(0, String.format("#%d %-10s AED %6.2f  %s  (%s)",
                                id, name, total, time, cook));
                    } catch (NumberFormatException ignored) {
                        // Skip malformed lines safely
                    }
                }
            }
        }
        return new HistoryLoadResult(lines, maxOrderId, historicalSales);
    }

    /**
     * Exports a formatted receipt text file to data/receipts/receipt_<id>.txt.
     */
    public synchronized File exportReceipt(Order order) throws IOException {
        ensureDirectories();
        File receiptFile = new File(receiptsDir, "receipt_" + order.getId() + ".txt");
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(receiptFile))) {
            writer.write(order.formatReceipt());
        }
        return receiptFile;
    }

    /**
     * Persists current menu stock levels to data/inventory.csv.
     */
    public synchronized void saveInventory(List<MenuItem> menu) throws IOException {
        ensureDirectories();
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(inventoryFile))) {
            writer.write("ItemID,Name,Stock");
            writer.newLine();
            for (MenuItem item : menu) {
                writer.write(item.getId() + "," + item.getName() + "," + item.getStock());
                writer.newLine();
            }
        }
    }

    /**
     * Restores menu stock levels from data/inventory.csv if present.
     */
    public synchronized void loadInventory(List<MenuItem> menu) throws IOException {
        if (!inventoryFile.exists()) {
            return;
        }
        Map<String, Integer> stockMap = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(inventoryFile))) {
            String row = reader.readLine(); // header
            while ((row = reader.readLine()) != null) {
                String[] parts = row.split(",");
                if (parts.length >= 3) {
                    try {
                        stockMap.put(parts[0].trim(), Integer.parseInt(parts[2].trim()));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        for (MenuItem item : menu) {
            Integer saved = stockMap.get(item.getId());
            if (saved != null) {
                item.setStock(saved);
            }
        }
    }

    /**
     * Value object returned when loading historical order logs from disk.
     */
    public static class HistoryLoadResult {
        private final List<String> formattedLines;
        private final int maxOrderId;
        private final double totalSales;

        public HistoryLoadResult(List<String> formattedLines, int maxOrderId, double totalSales) {
            this.formattedLines = formattedLines;
            this.maxOrderId = maxOrderId;
            this.totalSales = totalSales;
        }

        public List<String> getFormattedLines() {
            return formattedLines;
        }

        public int getMaxOrderId() {
            return maxOrderId;
        }

        public double getTotalSales() {
            return totalSales;
        }
    }
}
