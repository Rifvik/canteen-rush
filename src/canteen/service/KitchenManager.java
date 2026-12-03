package canteen.service;

import canteen.exception.InvalidOrderException;
import canteen.exception.OutOfStockException;
import canteen.model.BaseOrderLine;
import canteen.model.BeverageItem;
import canteen.model.DessertItem;
import canteen.model.ExtraCheeseDecorator;
import canteen.model.FoodItem;
import canteen.model.LargeSizeDecorator;
import canteen.model.MenuItem;
import canteen.model.Order;
import canteen.model.OrderStatus;
import canteen.model.Orderable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Coordinates menu inventory, order validation, multithreaded kitchen cooks,
 * file persistence, and Observer notifications.
 */
public class KitchenManager {
    private static final int COOK_COUNT = 3;

    private final List<MenuItem> menu = new ArrayList<>();
    private final Object inventoryLock = new Object();
    private final List<Order> sessionOrders = new CopyOnWriteArrayList<>();
    private final List<String> historyLines = new CopyOnWriteArrayList<>();
    private final BlockingQueue<Order> placedQueue = new LinkedBlockingQueue<>();
    private final List<OrderListener> listeners = new CopyOnWriteArrayList<>();
    private final List<Thread> cookThreads = new ArrayList<>();
    private final AtomicInteger nextOrderId = new AtomicInteger(1001);
    private final FileStorageManager storage;
    private final Random random = new Random();
    private double totalSales = 0.0;

    public KitchenManager(FileStorageManager storage) {
        this.storage = storage;
        initDefaultMenu();
        loadPersistedState();
        startCooks();
    }

    private void initDefaultMenu() {
        menu.add(new FoodItem("F1", "Chicken Burger", 18.00, 6, 20, false));
        menu.add(new FoodItem("F2", "Veg Burger", 15.00, 5, 20, true));
        menu.add(new FoodItem("F3", "Paneer Wrap", 16.00, 4, 18, true));
        menu.add(new BeverageItem("B1", "Iced Tea", 8.00, 2, 50, true));
        menu.add(new BeverageItem("B2", "Mango Smoothie", 12.00, 3, 25, true));
        menu.add(new DessertItem("D1", "Chocolate Brownie", 10.00, 3, 15, true));
        // Uses MenuItem.compareTo(MenuItem) via Comparable interface
        Collections.sort(menu);
    }

    private void loadPersistedState() {
        try {
            storage.loadInventory(menu);
            FileStorageManager.HistoryLoadResult loaded = storage.loadOrderHistory();
            historyLines.addAll(loaded.getFormattedLines());
            nextOrderId.set(loaded.getMaxOrderId() + 1);
            synchronized (inventoryLock) {
                totalSales = loaded.getTotalSales();
            }
        } catch (IOException ex) {
            System.err.println("Warning: could not load saved canteen data: " + ex.getMessage());
        }
    }

    private void startCooks() {
        for (int i = 1; i <= COOK_COUNT; i++) {
            String cookName = "Cook " + i;
            Thread worker = new Thread(new CookWorker(cookName), cookName);
            worker.setDaemon(true);
            cookThreads.add(worker);
            worker.start();
        }
    }

    public void addOrderListener(OrderListener listener) {
        listeners.add(listener);
    }

    private void notifyListeners() {
        for (OrderListener listener : listeners) {
            listener.onKitchenStateChanged();
        }
    }

    public List<MenuItem> getMenu() {
        return Collections.unmodifiableList(menu);
    }

    public List<Order> getSessionOrders() {
        return Collections.unmodifiableList(sessionOrders);
    }

    public List<String> getHistoryLines() {
        return Collections.unmodifiableList(historyLines);
    }

    public int getCookCount() {
        return COOK_COUNT;
    }

    public double getTotalSales() {
        synchronized (inventoryLock) {
            return totalSales;
        }
    }

    public FileStorageManager getStorage() {
        return storage;
    }

    /**
     * Builds a decorated Orderable line item using the Decorator Pattern.
     */
    public Orderable createOrderLine(MenuItem item, boolean extraCheese, boolean largeSize, int alreadyInCart)
            throws InvalidOrderException, OutOfStockException {
        if (item == null) {
            throw new InvalidOrderException("Please select a menu item first.");
        }
        synchronized (inventoryLock) {
            if (item.getStock() - alreadyInCart <= 0) {
                throw new OutOfStockException(item.getName(), item.getStock());
            }
        }
        Orderable line = new BaseOrderLine(item);
        if (extraCheese) {
            line = new ExtraCheeseDecorator(line);
        }
        if (largeSize) {
            line = new LargeSizeDecorator(line);
        }
        return line;
    }

    /**
     * Validates order preconditions, atomically reserves inventory, queues the order,
     * and exports a receipt text file.
     */
    public PlacedOrderResult placeOrder(String customerName, List<Orderable> items)
            throws InvalidOrderException, OutOfStockException {
        if (items == null || items.isEmpty()) {
            throw new InvalidOrderException("Cart is empty. Add at least one item before placing an order.");
        }
        if (customerName == null || customerName.trim().isEmpty()) {
            throw new InvalidOrderException("Please enter a customer name.");
        }

        String trimmedName = customerName.trim();
        synchronized (inventoryLock) {
            Map<MenuItem, Integer> needed = new HashMap<>();
            for (Orderable line : items) {
                MenuItem base = line.getBaseItem();
                needed.put(base, needed.getOrDefault(base, 0) + 1);
            }
            // Validate all items first so failure leaves stock untouched (atomic check)
            for (Map.Entry<MenuItem, Integer> entry : needed.entrySet()) {
                if (entry.getKey().getStock() < entry.getValue()) {
                    throw new OutOfStockException(entry.getKey().getName(), entry.getKey().getStock());
                }
            }
            for (Map.Entry<MenuItem, Integer> entry : needed.entrySet()) {
                entry.getKey().reserve(entry.getValue());
            }
            try {
                storage.saveInventory(menu);
            } catch (IOException ex) {
                System.err.println("Warning: could not persist inventory: " + ex.getMessage());
            }
        }

        Order order = new Order(nextOrderId.getAndIncrement(), trimmedName, items);
        sessionOrders.add(order);
        placedQueue.add(order);

        File receiptFile = null;
        try {
            receiptFile = storage.exportReceipt(order);
        } catch (IOException ex) {
            System.err.println("Warning: could not export receipt: " + ex.getMessage());
        }

        notifyListeners();
        return new PlacedOrderResult(order, receiptFile);
    }

    /**
     * Generates a burst of up to 10 random customer orders to simulate campus rush hour.
     */
    public int simulateRushHour() throws OutOfStockException {
        String[] names = {"Aisha", "Omar", "Priya", "Liam", "Sara", "Yusuf", "Mei", "Noah", "Fatima", "Ravi"};
        int placedCount = 0;

        for (String name : names) {
            MenuItem pick;
            synchronized (inventoryLock) {
                List<MenuItem> available = new ArrayList<>();
                for (MenuItem m : menu) {
                    if (m.getStock() > 0) {
                        available.add(m);
                    }
                }
                if (available.isEmpty()) {
                    break;
                }
                pick = available.get(random.nextInt(available.size()));
            }
            Orderable line = new BaseOrderLine(pick);
            if (random.nextInt(10) < 3) {
                line = new ExtraCheeseDecorator(line);
            }
            if (random.nextInt(10) < 3) {
                line = new LargeSizeDecorator(line);
            }
            try {
                placeOrder(name, Collections.singletonList(line));
                placedCount++;
            } catch (InvalidOrderException | OutOfStockException ignored) {
                // Continue with remaining names if an item sold out mid-burst
            }
        }

        if (placedCount == 0) {
            throw new OutOfStockException("All menu items", 0);
        }
        return placedCount;
    }

    /**
     * Restores all menu items to their default initial stock and persists to disk.
     */
    public void restockAll() {
        synchronized (inventoryLock) {
            for (MenuItem item : menu) {
                item.restockDefault();
            }
            try {
                storage.saveInventory(menu);
            } catch (IOException ex) {
                System.err.println("Warning: could not persist restocked inventory: " + ex.getMessage());
            }
        }
        notifyListeners();
    }

    public void shutdown() {
        for (Thread t : cookThreads) {
            t.interrupt();
        }
    }

    /**
     * Inner class implementing Runnable for each concurrent kitchen cook thread.
     */
    private class CookWorker implements Runnable {
        private final String cookName;

        CookWorker(String cookName) {
            this.cookName = cookName;
        }

        @Override
        public void run() {
            try {
                while (!Thread.currentThread().isInterrupted()) {
                    Order order = placedQueue.take(); // FIFO blocking retrieval
                    order.setAssignedCook(cookName);
                    order.setStatus(OrderStatus.PREPARING);
                    notifyListeners();

                    Thread.sleep(order.getPrepSeconds() * 1000L);

                    order.setStatus(OrderStatus.READY);
                    synchronized (inventoryLock) {
                        totalSales += order.getTotal();
                    }
                    historyLines.add(0, order.formatHistoryLine());
                    try {
                        storage.appendOrderHistory(order);
                    } catch (IOException ex) {
                        System.err.println("Warning: could not append order history: " + ex.getMessage());
                    }
                    notifyListeners();
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Result returned after successfully placing an order.
     */
    public static class PlacedOrderResult {
        private final Order order;
        private final File receiptFile;

        public PlacedOrderResult(Order order, File receiptFile) {
            this.order = order;
            this.receiptFile = receiptFile;
        }

        public Order getOrder() {
            return order;
        }

        public File getReceiptFile() {
            return receiptFile;
        }
    }
}
