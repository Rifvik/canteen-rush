package canteen.ui;

import javax.swing.Icon;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Custom Swing Icon implementation (CSF213 Week 9: The Icon interface type).
 * Draws a crisp colored circular badge for menu categories and kitchen status headers.
 */
public class StatusBadgeIcon implements Icon {
    private final int diameter;
    private final Color color;

    public StatusBadgeIcon(int diameter, Color color) {
        this.diameter = diameter;
        this.color = color;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.fillOval(x, y, diameter, diameter);
            g2.setColor(color.darker());
            g2.drawOval(x, y, diameter - 1, diameter - 1);
        } finally {
            g2.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return diameter;
    }

    @Override
    public int getIconHeight() {
        return diameter;
    }
}
