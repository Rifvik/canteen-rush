package canteen.web;

import canteen.exception.InvalidOrderException;
import canteen.exception.OutOfStockException;
import canteen.model.MenuItem;
import canteen.model.Order;
import canteen.model.OrderStatus;
import canteen.model.Orderable;
import canteen.service.FileStorageManager;
import canteen.service.KitchenManager;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Pure Java HTTP web interface for Canteen Rush using JDK's built-in HttpServer.
 * Zero JavaScript or external frameworks — reuses the exact same OOP model,
 * Decorator add-ons, custom exceptions, FileStorageManager, and 3-thread KitchenManager.
 */
public class CanteenWebServer {

    private static class SessionState {
        final List<Orderable> cart = new ArrayList<>();
        String errorMessage;
        String infoMessage;
        String lastReceipt;
        String lastReceiptPath;
    }

    private final KitchenManager kitchen;
    private final Map<String, SessionState> sessions = new ConcurrentHashMap<>();

    public CanteenWebServer(KitchenManager kitchen) {
        this.kitchen = kitchen;
    }

    public static void main(String[] args) throws IOException {
        String portEnv = System.getenv("PORT");
        int port = 80;
        if (portEnv != null && !portEnv.trim().isEmpty()) {
            port = Integer.parseInt(portEnv.trim());
        } else if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }

        String dataDir = System.getenv("CANTEEN_DATA_DIR");
        if (dataDir == null || dataDir.trim().isEmpty()) {
            dataDir = "data";
        }

        FileStorageManager storage = new FileStorageManager(dataDir);
        KitchenManager kitchen = new KitchenManager(storage);
        CanteenWebServer app = new CanteenWebServer(kitchen);

        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.createContext("/", app::handleHome);
        server.createContext("/board", app::handleBoardFrame);
        server.createContext("/cart/add", app::handleAddToCart);
        server.createContext("/cart/clear", app::handleClearCart);
        server.createContext("/order/place", app::handlePlaceOrder);
        server.createContext("/rush", app::handleRushHour);
        server.createContext("/restock", app::handleRestock);
        server.createContext("/health", ex -> sendText(ex, 200, "OK"));
        server.setExecutor(Executors.newCachedThreadPool());

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(2);
            kitchen.shutdown();
        }));

        server.start();
        System.out.println("Canteen Rush Pure-Java Web Server listening on port " + port);
    }

    // ---------- Session & HTTP Helpers ----------

    private String resolveSessionId(HttpExchange ex) {
        List<String> cookies = ex.getRequestHeaders().get("Cookie");
        if (cookies != null) {
            for (String header : cookies) {
                for (String part : header.split(";")) {
                    String trimmed = part.trim();
                    if (trimmed.startsWith("canteen_sid=")) {
                        String val = trimmed.substring("canteen_sid=".length()).trim();
                        if (!val.isEmpty()) {
                            return val;
                        }
                    }
                }
            }
        }
        String sid = UUID.randomUUID().toString();
        ex.getResponseHeaders().add("Set-Cookie", "canteen_sid=" + sid + "; Path=/; HttpOnly; SameSite=Lax");
        return sid;
    }

    private SessionState getSession(HttpExchange ex) {
        String sid = resolveSessionId(ex);
        return sessions.computeIfAbsent(sid, k -> new SessionState());
    }

    private Map<String, String> parseFormBody(HttpExchange ex) throws IOException {
        Map<String, String> map = new HashMap<>();
        try (InputStream in = ex.getRequestBody()) {
            String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            if (!raw.isEmpty()) {
                for (String pair : raw.split("&")) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) {
                        String key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                        String val = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                        map.put(key, val);
                    }
                }
            }
        }
        return map;
    }

    private void redirectHome(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Location", "/");
        ex.sendResponseHeaders(303, -1);
        ex.close();
    }

    private static void sendHtml(HttpExchange ex, int status, String html) throws IOException {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void sendText(HttpExchange ex, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    // ---------- Route Handlers ----------

    private void handleAddToCart(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            redirectHome(ex);
            return;
        }
        SessionState session = getSession(ex);
        Map<String, String> form = parseFormBody(ex);
        String itemId = form.get("itemId");
        boolean cheese = "on".equals(form.get("cheese"));
        boolean large = "on".equals(form.get("large"));

        MenuItem selected = null;
        if (itemId != null) {
            for (MenuItem m : kitchen.getMenu()) {
                if (m.getId().equals(itemId)) {
                    selected = m;
                    break;
                }
            }
        }

        synchronized (session) {
            session.errorMessage = null;
            session.infoMessage = null;
            int inCart = 0;
            if (selected != null) {
                for (Orderable l : session.cart) {
                    if (l.getBaseItem() == selected) inCart++;
                }
            }
            try {
                Orderable line = kitchen.createOrderLine(selected, cheese, large, inCart);
                session.cart.add(line);
                session.infoMessage = "Added to cart: " + line.getDescription();
            } catch (InvalidOrderException | OutOfStockException err) {
                session.errorMessage = err.getMessage();
            }
        }
        redirectHome(ex);
    }

    private void handleClearCart(HttpExchange ex) throws IOException {
        if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
            SessionState session = getSession(ex);
            synchronized (session) {
                session.cart.clear();
                session.errorMessage = null;
                session.infoMessage = "Cart cleared.";
            }
        }
        redirectHome(ex);
    }

    private void handlePlaceOrder(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            redirectHome(ex);
            return;
        }
        SessionState session = getSession(ex);
        Map<String, String> form = parseFormBody(ex);
        String customerName = form.getOrDefault("customerName", "");

        synchronized (session) {
            session.errorMessage = null;
            session.infoMessage = null;
            try {
                KitchenManager.PlacedOrderResult res = kitchen.placeOrder(customerName, session.cart);
                session.cart.clear();
                session.lastReceipt = res.getOrder().formatReceipt();
                session.lastReceiptPath = res.getReceiptFile() != null ? res.getReceiptFile().getPath() : "";
                session.infoMessage = "Order #" + res.getOrder().getId() + " placed for " + res.getOrder().getCustomerName() + "!";
            } catch (InvalidOrderException | OutOfStockException err) {
                session.errorMessage = err.getMessage();
            }
        }
        redirectHome(ex);
    }

    private void handleRushHour(HttpExchange ex) throws IOException {
        if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
            SessionState session = getSession(ex);
            synchronized (session) {
                session.errorMessage = null;
                try {
                    int made = kitchen.simulateRushHour();
                    session.infoMessage = "Rush hour triggered: " + made + " orders queued across 3 cooks.";
                } catch (OutOfStockException err) {
                    session.errorMessage = err.getMessage() + " Click 'Restock menu' to replenish.";
                }
            }
        }
        redirectHome(ex);
    }

    private void handleRestock(HttpExchange ex) throws IOException {
        if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
            SessionState session = getSession(ex);
            kitchen.restockAll();
            synchronized (session) {
                session.errorMessage = null;
                session.infoMessage = "All menu items restocked to default inventory levels.";
            }
        }
        redirectHome(ex);
    }

    // ---------- Pure Java HTML Views (Zero JavaScript) ----------

    private void handleHome(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (!"/".equals(path)) {
            sendText(ex, 404, "Not Found");
            return;
        }
        SessionState session = getSession(ex);

        List<Orderable> cartCopy;
        String errMsg;
        String infoMsg;
        String receipt;
        String receiptPath;
        synchronized (session) {
            cartCopy = new ArrayList<>(session.cart);
            errMsg = session.errorMessage;
            infoMsg = session.infoMessage;
            receipt = session.lastReceipt;
            receiptPath = session.lastReceiptPath;
            session.errorMessage = null;
            session.infoMessage = null;
        }

        double cartTotal = 0.0;
        for (Orderable item : cartCopy) {
            cartTotal += item.getPrice();
        }

        StringBuilder html = new StringBuilder(8192);
        html.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'>")
            .append("<meta name='viewport' content='width=device-width, initial-scale=1.0'>")
            .append("<title>Canteen Rush — Pure Java Campus Canteen Simulator</title>")
            .append("<style>")
            .append("*{box-sizing:border-box;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;}")
            .append("body{margin:0;background:#f5f7fa;color:#2b2f32;padding:18px;}")
            .append(".shell{max-width:1280px;margin:0 auto;background:#fff;border:1px solid #c8cdd2;border-radius:10px;padding:18px;box-shadow:0 4px 16px rgba(0,0,0,.05);}")
            .append(".topbar{display:flex;justify-content:space-between;align-items:center;border-bottom:1px solid #c8cdd2;padding-bottom:12px;margin-bottom:16px;flex-wrap:wrap;gap:10px;}")
            .append(".topbar h1{margin:0;font-size:26px;color:#1b365d;}.subtitle{font-size:13px;color:#5c646b;margin-top:2px;}")
            .append(".actions{display:flex;gap:8px;}")
            .append(".btn{border:none;border-radius:6px;padding:10px 16px;font-weight:700;font-size:14px;cursor:pointer;color:#fff;}")
            .append(".btn-primary{background:#0b5ed7;}.btn-primary:hover{background:#094db1;}")
            .append(".btn-slate{background:#495057;}.btn-slate:hover{background:#343a40;}")
            .append(".btn-full{width:100%;margin-top:8px;}")
            .append(".alert{padding:10px 14px;border-radius:6px;margin-bottom:12px;font-size:14px;font-weight:600;}")
            .append(".alert-err{background:#fdeaea;color:#b91c1c;border:1px solid #f5c2c7;}")
            .append(".alert-ok{background:#e3f6e8;color:#146c43;border:1px solid #badbcc;}")
            .append(".grid{display:grid;grid-template-columns:1fr 1fr 1.15fr;gap:16px;}")
            .append("@media(max-width:960px){.grid{grid-template-columns:1fr;}}")
            .append(".col{border:1px solid #c8cdd2;border-radius:8px;padding:14px;background:#fff;display:flex;flex-direction:column;}")
            .append(".col h2{margin:0 0 10px 0;font-size:18px;color:#1b365d;}")
            .append(".menu-item{display:flex;align-items:flex-start;gap:10px;padding:9px 10px;border:1px solid #dee2e6;border-radius:6px;margin-bottom:7px;cursor:pointer;}")
            .append(".menu-item:hover{background:#f0f6ff;border-color:#0b5ed7;}")
            .append(".menu-item.soldout{opacity:.55;background:#f8f9fa;cursor:not-allowed;}")
            .append(".badge{font-size:11px;font-weight:700;padding:2px 6px;border-radius:4px;background:#e8f1fc;color:#0b5ed7;margin-left:6px;}")
            .append(".meta{font-size:13px;color:#495057;margin-top:2px;}.note{font-size:11px;color:#6c757d;}")
            .append(".out{color:#c62828;font-weight:700;}")
            .append(".addons{margin:10px 0 4px 0;padding:10px;background:#f8f9fa;border:1px solid #dee2e6;border-radius:6px;}")
            .append(".addons label{display:block;font-size:14px;margin:5px 0;cursor:pointer;}")
            .append(".cart-box{border:1px solid #c8cdd2;border-radius:6px;min-height:190px;padding:10px;background:#fcfdff;font-size:14px;line-height:1.6;}")
            .append(".total{font-size:18px;font-weight:700;margin:12px 0;color:#1b365d;}")
            .append("input[type=text]{width:100%;padding:9px 10px;border:1px solid #c8cdd2;border-radius:6px;font-size:14px;margin-top:4px;}")
            .append(".receipt{margin-top:12px;border:2px solid #0b5ed7;border-radius:8px;padding:10px;background:#f8fafc;}")
            .append(".receipt pre{margin:0;font-family:Consolas,monospace;font-size:12px;white-space:pre-wrap;}")
            .append("iframe.board-frame{width:100%;height:610px;border:none;}")
            .append(".statusbar{margin-top:14px;padding:8px 12px;background:#f4f6f8;border:1px solid #c8cdd2;border-radius:6px;font-size:13px;color:#495057;display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px;}")
            .append("</style></head><body><div class='shell'>");

        // Top Bar
        html.append("<div class='topbar'><div><h1>Canteen Rush</h1>")
            .append("<div class='subtitle'>100% Pure Java Server &amp; Multithreaded Kitchen Simulator · 3 Concurrent Cook Threads · Zero JavaScript</div></div>")
            .append("<div class='actions'>")
            .append("<form method='POST' action='/restock'><button class='btn btn-slate' type='submit'>Restock menu</button></form>")
            .append("<form method='POST' action='/rush'><button class='btn btn-primary' type='submit'>Rush hour</button></form>")
            .append("</div></div>");

        if (errMsg != null) {
            html.append("<div class='alert alert-err'>Error: ").append(esc(errMsg)).append("</div>");
        }
        if (infoMsg != null) {
            html.append("<div class='alert alert-ok'>").append(esc(infoMsg)).append("</div>");
        }

        html.append("<div class='grid'>");

        // Column 1: Menu
        html.append("<div class='col'><h2>Menu (Sorted by Category)</h2><form method='POST' action='/cart/add'>");
        boolean checkedFirst = false;
        for (MenuItem m : kitchen.getMenu()) {
            boolean out = m.getStock() <= 0;
            html.append("<label class='menu-item").append(out ? " soldout" : "").append("'>")
                .append("<input type='radio' name='itemId' value='").append(esc(m.getId())).append("'");
            if (out) {
                html.append(" disabled");
            } else if (!checkedFirst) {
                html.append(" checked");
                checkedFirst = true;
            }
            html.append("><div><div><b>").append(esc(m.getName())).append("</b>")
                .append("<span class='badge'>").append(esc(m.getCategory())).append("</span></div>")
                .append("<div class='meta'>AED ").append(String.format("%.2f", m.getBasePrice()))
                .append(" &middot; ").append(m.getPrepSeconds()).append("s &middot; ")
                .append(out ? "<span class='out'>0 Out of stock</span>" : "stock <b>" + m.getStock() + "</b>")
                .append("</div><div class='note'>").append(esc(m.getPrepNote())).append("</div></div></label>");
        }
        html.append("<div class='addons'><div style='font-size:12px;font-weight:700;color:#495057;'>Optional Add-Ons (Decorator Pattern):</div>")
            .append("<label><input type='checkbox' name='cheese'> Extra cheese (+AED 3.00)</label>")
            .append("<label><input type='checkbox' name='large'> Large size (+AED 4.00)</label></div>")
            .append("<button class='btn btn-primary btn-full' type='submit'>Add to cart</button>")
            .append("</form></div>");

        // Column 2: Customer Cart
        html.append("<div class='col'><h2>Customer Cart</h2><div class='cart-box'>");
        if (cartCopy.isEmpty()) {
            html.append("<span style='color:#6c757d;'>Cart is empty. Select a menu item and click 'Add to cart'.</span>");
        } else {
            for (Orderable line : cartCopy) {
                html.append("<div>&bull; ").append(esc(line.toString())).append("</div>");
            }
        }
        html.append("</div><div class='total'>Total: AED ").append(String.format("%.2f", cartTotal)).append("</div>")
            .append("<form method='POST' action='/order/place'>")
            .append("<label style='font-size:14px;font-weight:600;'>Customer name")
            .append("<input type='text' name='customerName' placeholder='Enter student / staff name' required></label>")
            .append("<button class='btn btn-primary btn-full' type='submit'>Place order</button></form>")
            .append("<form method='POST' action='/cart/clear'>")
            .append("<button class='btn btn-slate btn-full' type='submit'>Clear cart</button></form>");

        if (receipt != null) {
            html.append("<div class='receipt'><div style='font-weight:700;color:#0b5ed7;margin-bottom:6px;'>Order Receipt (Exported)</div><pre>")
                .append(esc(receipt))
                .append("</pre>");
            if (receiptPath != null && !receiptPath.isEmpty()) {
                html.append("<div style='font-size:11px;color:#495057;margin-top:4px;'>Saved to: ").append(esc(receiptPath)).append("</div>");
            }
            html.append("</div>");
        }
        html.append("</div>");

        // Column 3: Live Kitchen Board via Pure-HTML auto-refreshing iframe (never disrupts form typing)
        html.append("<div class='col' style='padding:10px;'>")
            .append("<iframe class='board-frame' src='/board' title='Live Kitchen Board'></iframe>")
            .append("</div>");

        html.append("</div>"); // grid

        // Status Bar
        html.append("<div class='statusbar'><span><b>Runtime:</b> Pure Java 21 (com.sun.net.httpserver) &middot; <b>Active Cooks:</b> ")
            .append(kitchen.getCookCount())
            .append("</span><span><b>Completed Orders:</b> ").append(kitchen.getHistoryLines().size())
            .append(" &middot; <b>Total Sales:</b> AED ").append(String.format("%.2f", kitchen.getTotalSales()))
            .append("</span></div>");

        html.append("</div></body></html>");
        sendHtml(ex, 200, html.toString());
    }

    /**
     * Renders the Live Kitchen Board & CSV Order History inside an auto-refreshing iframe.
     * Uses pure HTML meta refresh (zero JavaScript).
     */
    private void handleBoardFrame(HttpExchange ex) throws IOException {
        List<String> placed = new ArrayList<>();
        List<String> preparing = new ArrayList<>();
        List<String> ready = new ArrayList<>();
        for (Order o : kitchen.getSessionOrders()) {
            if (o.getStatus() == OrderStatus.PLACED) {
                placed.add("#" + o.getId() + " " + o.getCustomerName());
            } else if (o.getStatus() == OrderStatus.PREPARING) {
                preparing.add("#" + o.getId() + " " + o.getCustomerName() + " — " + o.getAssignedCook());
            } else if (o.getStatus() == OrderStatus.READY) {
                ready.add("#" + o.getId() + " " + o.getCustomerName());
            }
        }

        StringBuilder html = new StringBuilder(4096);
        html.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'>")
            .append("<meta http-equiv='refresh' content='2'>")
            .append("<style>")
            .append("*{box-sizing:border-box;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;}")
            .append("body{margin:0;padding:4px;background:#fff;color:#2b2f32;}")
            .append("h2{margin:0 0 8px 0;font-size:18px;color:#1b365d;display:flex;justify-content:space-between;align-items:center;}")
            .append(".live{font-size:11px;color:#146c43;background:#e3f6e8;padding:2px 7px;border-radius:10px;}")
            .append(".sec{margin-bottom:9px;border:1px solid #c8cdd2;border-radius:6px;overflow:hidden;}")
            .append(".sec-h{padding:5px 9px;font-size:13px;font-weight:700;border-left:6px solid;}")
            .append(".h-placed{background:#ffebc2;border-color:#b28735;}")
            .append(".h-prep{background:#d6e8ff;border-color:#4b7bb8;}")
            .append(".h-ready{background:#cff2d8;border-color:#3b9454;}")
            .append(".sec-b{height:94px;overflow-y:auto;padding:5px 7px;font-size:13px;}")
            .append(".card{padding:4px 7px;border:1px solid #dee2e6;border-radius:4px;margin-bottom:4px;background:#fff;}")
            .append(".empty{color:#868e96;font-size:12px;padding:4px;}")
            .append(".hist{border:1px solid #c8cdd2;border-radius:6px;padding:7px;height:132px;overflow-y:auto;font-family:Consolas,monospace;font-size:11.5px;background:#fcfdff;white-space:pre;}")
            .append(".sales{margin-top:6px;font-size:12px;font-weight:700;color:#1b365d;}")
            .append("</style></head><body>")
            .append("<h2>Live Kitchen Board <span class='live'>Auto-refresh 2s</span></h2>");

        appendSection(html, "Placed (FIFO Queue)", "h-placed", placed);
        appendSection(html, "Preparing (3 Cook Threads)", "h-prep", preparing);
        appendSection(html, "Ready for Pickup", "h-ready", ready);

        html.append("<div style='font-size:13px;font-weight:700;margin:6px 0 4px 0;'>Order History (Persisted to CSV)</div>")
            .append("<div class='hist'>");
        List<String> hist = kitchen.getHistoryLines();
        if (hist.isEmpty()) {
            html.append("No completed orders yet.");
        } else {
            for (String line : hist) {
                html.append(esc(line)).append('\n');
            }
        }
        html.append("</div>")
            .append("<div class='sales'>Completed: ").append(hist.size())
            .append(" &middot; Total Sales: AED ").append(String.format("%.2f", kitchen.getTotalSales()))
            .append("</div></body></html>");

        sendHtml(ex, 200, html.toString());
    }

    private static void appendSection(StringBuilder html, String title, String hdrClass, List<String> rows) {
        html.append("<div class='sec'><div class='sec-h ").append(hdrClass).append("'>")
            .append(esc(title)).append(" (").append(rows.size()).append(")</div><div class='sec-b'>");
        if (rows.isEmpty()) {
            html.append("<div class='empty'>None</div>");
        } else {
            for (String r : rows) {
                html.append("<div class='card'>").append(esc(r)).append("</div>");
            }
        }
        html.append("</div></div>");
    }
}
