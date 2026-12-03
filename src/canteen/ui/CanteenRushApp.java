package canteen.ui;

import canteen.service.FileStorageManager;
import canteen.service.KitchenManager;

import javax.swing.SwingUtilities;

/**
 * Entry point for the Canteen Rush desktop application.
 */
public class CanteenRushApp {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            FileStorageManager storage = new FileStorageManager("data");
            KitchenManager kitchen = new KitchenManager(storage);
            CanteenRushFrame frame = new CanteenRushFrame(kitchen);
            frame.setVisible(true);
        });
    }
}
