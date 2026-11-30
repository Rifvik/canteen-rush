import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Canteen Rush: campus canteen order and kitchen simulator (Java Swing). */
public class CanteenRush extends JFrame {

    // ---------- Model ----------
    static class MenuItem {
        final String name; final double price; final int prepSeconds; int stock;
        MenuItem(String n, double p, int s, int st) { name = n; price = p; prepSeconds = s; stock = st; }
    }

    static class Line {
        final MenuItem item; final boolean cheese, large;
        Line(MenuItem i, boolean c, boolean l) { item = i; cheese = c; large = l; }
        double price() { return item.price + (cheese ? 3 : 0) + (large ? 4 : 0); }
        public String toString() {
            StringBuilder sb = new StringBuilder(item.name);
            if (cheese) sb.append(", extra cheese");
            if (large) sb.append(", large");
            return sb.append(String.format(" - %.2f", price())).toString();
        }
    }

    enum Status { PLACED, PREPARING, READY }

    static class Order {
        final int id; final String name; final List<Line> lines; final String time;
        volatile Status status = Status.PLACED; volatile String cook;
        Order(int id, String name, List<Line> lines) {
            this.id = id; this.name = name; this.lines = lines;
            this.time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
        }
        double total() { return lines.stream().mapToDouble(Line::price).sum(); }
        int prepSeconds() { return lines.stream().mapToInt(l -> l.item.prepSeconds).max().orElse(0); }
    }

    // ---------- State ----------
    private final List<MenuItem> menu = List.of(
            new MenuItem("Chicken Burger", 18.00, 6, 20),
            new MenuItem("Veg Burger", 15.00, 5, 20),
            new MenuItem("Iced Tea", 8.00, 2, 50),
            new MenuItem("Brownie", 10.00, 3, 15));
    private final List<Line> cart = new ArrayList<>();
    private final List<Order> allOrders = new CopyOnWriteArrayList<>();
    private final List<Order> history = new CopyOnWriteArrayList<>();
    private final AtomicInteger nextId = new AtomicInteger(1001);
    /** FIFO queue: take() hands each order to exactly one cook, oldest first. */
    private final BlockingQueue<Order> placedQueue = new LinkedBlockingQueue<>();
    private final Random random = new Random();

    // ---------- UI ----------
    private static final Color BLUE = new Color(0x0B5ED7);
    private static final Color TEXT = new Color(0x333333);
    private static final Color BORDER = new Color(0xBBBBBB);
    private static final Font FONT = new Font("SansSerif", Font.PLAIN, 16);
    private static final Font BOLD = FONT.deriveFont(Font.BOLD);

    private final DefaultListModel<MenuItem> menuModel = new DefaultListModel<>();
    private final JList<MenuItem> menuList = new JList<>(menuModel);
    private final JCheckBox cheeseBox = new JCheckBox("Extra cheese (+3)");
    private final JCheckBox largeBox = new JCheckBox("Large size (+4)");
    private final JTextArea cartArea = new JTextArea(10, 22);
    private final JLabel totalLabel = new JLabel("Total: AED 0.00");
    private final JTextField nameField = new JTextField();
    private final DefaultListModel<String> placedModel = new DefaultListModel<>();
    private final DefaultListModel<String> preparingModel = new DefaultListModel<>();
    private final DefaultListModel<String> readyModel = new DefaultListModel<>();
    private final JTextArea historyArea = new JTextArea(5, 22);

    public CanteenRush() {
        super("Canteen Rush");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout(16, 16));
        root.setBackground(Color.WHITE);
        root.setBorder(new EmptyBorder(16, 16, 16, 16));
        root.add(topBar(), BorderLayout.NORTH);
        JPanel cols = new JPanel(new GridLayout(1, 3, 16, 0));
        cols.setOpaque(false);
        cols.add(menuPanel()); cols.add(cartPanel()); cols.add(boardPanel());
        root.add(cols, BorderLayout.CENTER);
        setContentPane(root);
        setSize(1100, 760);
        setLocationRelativeTo(null);
        for (int i = 1; i <= 3; i++) startCook("Cook " + i);
    }

    private JPanel topBar() {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(new MatteBorder(0, 0, 1, 0, BORDER));
        JLabel title = new JLabel("Canteen Rush");
        title.setFont(FONT.deriveFont(Font.BOLD, 28f)); title.setForeground(TEXT);
        p.add(title, BorderLayout.WEST);
        JButton rush = button("Rush hour");
        rush.addActionListener(e -> rushHour());
        p.add(rush, BorderLayout.EAST);
        return p;
    }

    private JPanel menuPanel() {
        JPanel p = column("Menu");
        menu.forEach(menuModel::addElement);
        menuList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        menuList.setFixedCellHeight(56);
        menuList.setCellRenderer((list, item, idx, sel, focus) -> {
            boolean out = item.stock <= 0;
            JLabel l = new JLabel("<html><b>" + item.name + "</b><br>AED " + String.format("%.2f", item.price)
                    + " · " + item.prepSeconds + "s · stock "
                    + (out ? "<font color='#C62828'><b>0 Out of stock</b></font>" : item.stock) + "</html>");
            l.setFont(FONT); l.setOpaque(true);
            l.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, BORDER), new EmptyBorder(4, 8, 4, 8)));
            l.setBackground(sel && !out ? BLUE : Color.WHITE);
            l.setForeground(out ? Color.GRAY : sel ? Color.WHITE : TEXT);
            return l;
        });
        // Disabled rows: selecting a sold-out item is refused with a dialog.
        menuList.addListSelectionListener(e -> {
            MenuItem m = menuList.getSelectedValue();
            if (!e.getValueIsAdjusting() && m != null && m.stock <= 0) {
                menuList.clearSelection();
                error("Out of stock", m.name + " is sold out.");
            }
        });
        JScrollPane sp = new JScrollPane(menuList);
        sp.setBorder(new LineBorder(BORDER));
        p.add(sp);
        p.add(Box.createVerticalStrut(8));
        for (JCheckBox c : new JCheckBox[]{cheeseBox, largeBox}) {
            c.setFont(FONT); c.setOpaque(false); c.setAlignmentX(LEFT_ALIGNMENT); p.add(c);
        }
        p.add(Box.createVerticalStrut(8));
        JButton add = button("Add to cart");
        add.addActionListener(e -> addToCart());
        p.add(add);
        return p;
    }

    private JPanel cartPanel() {
        JPanel p = column("Cart");
        cartArea.setEditable(false); cartArea.setFont(FONT);
        JScrollPane sp = new JScrollPane(cartArea);
        sp.setBorder(new LineBorder(BORDER)); sp.setAlignmentX(LEFT_ALIGNMENT);
        p.add(sp);
        p.add(Box.createVerticalStrut(8));
        totalLabel.setFont(BOLD); p.add(totalLabel);
        p.add(Box.createVerticalStrut(16));
        JLabel nl = new JLabel("Customer name"); nl.setFont(FONT); p.add(nl);
        nameField.setFont(FONT); nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        nameField.setAlignmentX(LEFT_ALIGNMENT);
        p.add(nameField);
        p.add(Box.createVerticalStrut(8));
        JButton place = button("Place order");
        place.addActionListener(e -> placeOrder());
        p.add(place);
        p.add(Box.createVerticalGlue());
        return p;
    }

    private JPanel boardPanel() {
        JPanel p = column("Order board");
        p.add(section("Placed", new Color(0xFFEBC2), placedModel));
        p.add(section("Preparing", new Color(0xD6E8FF), preparingModel));
        p.add(section("Ready", new Color(0xCFF2D8), readyModel));
        JLabel h = new JLabel("Order history"); h.setFont(BOLD); p.add(h);
        historyArea.setEditable(false); historyArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JScrollPane sp = new JScrollPane(historyArea);
        sp.setBorder(new LineBorder(BORDER)); sp.setAlignmentX(LEFT_ALIGNMENT);
        p.add(sp);
        return p;
    }

    private JPanel section(String title, Color tint, DefaultListModel<String> model) {
        JPanel s = new JPanel(new BorderLayout());
        s.setOpaque(false); s.setAlignmentX(LEFT_ALIGNMENT);
        s.setBorder(new EmptyBorder(0, 0, 8, 0));
        JLabel h = new JLabel(title);
        h.setFont(BOLD); h.setOpaque(true); h.setBackground(tint); h.setForeground(TEXT);
        h.setBorder(new CompoundBorder(new MatteBorder(0, 6, 0, 0, tint.darker().darker()), new EmptyBorder(4, 8, 4, 8)));
        s.add(h, BorderLayout.NORTH);
        JList<String> list = new JList<>(model);
        list.setFont(FONT);
        list.setCellRenderer((l, v, i, sel, f) -> {
            JLabel c = new JLabel(v); c.setFont(FONT);
            c.setBorder(new CompoundBorder(new EmptyBorder(2, 0, 2, 0),
                    new CompoundBorder(new LineBorder(BORDER), new EmptyBorder(4, 8, 4, 8))));
            return c;
        });
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(new LineBorder(BORDER)); sp.setPreferredSize(new Dimension(300, 120));
        s.add(sp, BorderLayout.CENTER);
        return s;
    }

    private JPanel column(String title) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(Color.WHITE);
        p.setBorder(new CompoundBorder(new LineBorder(BORDER), new EmptyBorder(16, 16, 16, 16)));
        JLabel h = new JLabel(title); h.setFont(FONT.deriveFont(Font.BOLD, 20f)); h.setForeground(TEXT);
        p.add(h); p.add(Box.createVerticalStrut(8));
        return p;
    }

    private JButton button(String text) {
        JButton b = new JButton(text);
        b.setFont(BOLD); b.setBackground(BLUE); b.setForeground(Color.WHITE);
        b.setFocusPainted(false); b.setOpaque(true); b.setBorderPainted(false);
        b.setAlignmentX(LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        b.getModel().addChangeListener(e -> b.setBackground(b.getModel().isRollover() ? BLUE.darker() : BLUE));
        return b;
    }

    // ---------- Actions ----------
    private long inCart(MenuItem m) { return cart.stream().filter(l -> l.item == m).count(); }

    private void addToCart() {
        MenuItem m = menuList.getSelectedValue();
        if (m == null) { error("Invalid order", "Select a menu item first."); return; }
        synchronized (menu) {
            if (m.stock - inCart(m) <= 0) { error("Out of stock", m.name + " is sold out."); return; }
        }
        cart.add(new Line(m, cheeseBox.isSelected(), largeBox.isSelected()));
        refreshCart();
    }

    private void placeOrder() {
        String name = nameField.getText().trim();
        if (cart.isEmpty() || name.isEmpty()) {
            error("Invalid order", "Add at least one item and enter a customer name.");
            return;
        }
        synchronized (menu) {
            for (Line l : cart) if (l.item.stock <= 0) { error("Out of stock", l.item.name + " is sold out."); return; }
            for (Line l : cart) l.item.stock--;
        }
        Order o = submit(name, new ArrayList<>(cart));
        cart.clear(); nameField.setText("");
        refreshCart(); menuList.repaint();
        showReceipt(o);
    }

    private void rushHour() {
        String[] names = {"Aisha", "Omar", "Priya", "Liam", "Sara", "Yusuf", "Mei", "Noah", "Fatima", "Ravi"};
        int made = 0;
        for (String n : names) {
            MenuItem pick;
            synchronized (menu) {
                List<MenuItem> avail = menu.stream().filter(m -> m.stock > 0).toList();
                if (avail.isEmpty()) break;
                pick = avail.get(random.nextInt(avail.size()));
                pick.stock--;
            }
            submit(n, List.of(new Line(pick, random.nextInt(10) < 3, random.nextInt(10) < 3)));
            made++;
        }
        menuList.repaint();
        if (made == 0) error("Out of stock", "Everything is sold out.");
    }

    private Order submit(String name, List<Line> lines) {
        Order o = new Order(nextId.getAndIncrement(), name, lines);
        allOrders.add(o);
        placedQueue.add(o);
        refreshBoard();
        return o;
    }

    // ---------- Kitchen ----------
    private void startCook(String cookName) {
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    Order o = placedQueue.take();           // oldest first, one cook per order
                    o.cook = cookName; o.status = Status.PREPARING;
                    SwingUtilities.invokeLater(this::refreshBoard);
                    Thread.sleep(o.prepSeconds() * 1000L);  // longest prep time among its items
                    o.status = Status.READY;
                    history.add(0, o);
                    SwingUtilities.invokeLater(this::refreshBoard);
                }
            } catch (InterruptedException ignored) { }
        }, cookName);
        t.setDaemon(true);
        t.start();
    }

    // ---------- Refresh ----------
    private void refreshCart() {
        StringBuilder sb = new StringBuilder();
        for (Line l : cart) sb.append(l).append('\n');
        cartArea.setText(sb.toString());
        totalLabel.setText(String.format("Total: AED %.2f", cart.stream().mapToDouble(Line::price).sum()));
    }

    private void refreshBoard() {
        placedModel.clear(); preparingModel.clear(); readyModel.clear();
        for (Order o : allOrders) {
            switch (o.status) {
                case PLACED -> placedModel.addElement("#" + o.id + " " + o.name);
                case PREPARING -> preparingModel.addElement("#" + o.id + " " + o.name + " — " + o.cook);
                case READY -> readyModel.addElement("#" + o.id + " " + o.name);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Order o : history)
            sb.append(String.format("#%d %-8s AED %6.2f %s%n", o.id, o.name, o.total(), o.time));
        historyArea.setText(sb.toString());
    }

    // ---------- Dialogs ----------
    private void error(String title, String msg) {
        JOptionPane.showMessageDialog(this, msg, title, JOptionPane.ERROR_MESSAGE);
    }

    private void showReceipt(Order o) {
        StringBuilder sb = new StringBuilder();
        sb.append("Order #").append(o.id).append('\n')
          .append("Name:  ").append(o.name).append('\n')
          .append("Time:  ").append(o.time).append('\n')
          .append("-".repeat(32)).append('\n');
        for (Line l : o.lines) sb.append(l).append('\n');
        sb.append("-".repeat(32)).append('\n')
          .append(String.format("Total: AED %.2f", o.total()));
        JTextArea ta = new JTextArea(sb.toString());
        ta.setEditable(false); ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 15));
        JOptionPane.showOptionDialog(this, ta, "Receipt", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new Object[]{"Close"}, "Close");
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new CanteenRush().setVisible(true));
    }
}
