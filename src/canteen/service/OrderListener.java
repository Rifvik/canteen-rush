package canteen.service;

/**
 * Observer interface notified whenever orders or inventory state change in KitchenManager.
 */
public interface OrderListener {
    void onKitchenStateChanged();
}
