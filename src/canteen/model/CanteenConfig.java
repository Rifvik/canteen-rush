package canteen.model;

/**
 * Singleton Pattern (CSF213 Week 14): holds centralized configuration shared across
 * the desktop Swing GUI, pure-Java web server, and kitchen simulation engine.
 */
public final class CanteenConfig {
    private static volatile CanteenConfig instance;

    private final String canteenName = "Canteen Rush";
    private final String currencyCode = "AED";
    private final int cookCount = 3;
    private final long readyExpiryMillis = 15L * 60L * 1000L;

    private CanteenConfig() {
    }

    public static CanteenConfig getInstance() {
        if (instance == null) {
            synchronized (CanteenConfig.class) {
                if (instance == null) {
                    instance = new CanteenConfig();
                }
            }
        }
        return instance;
    }

    public String getCanteenName() {
        return canteenName;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public int getCookCount() {
        return cookCount;
    }

    public long getReadyExpiryMillis() {
        return readyExpiryMillis;
    }
}
