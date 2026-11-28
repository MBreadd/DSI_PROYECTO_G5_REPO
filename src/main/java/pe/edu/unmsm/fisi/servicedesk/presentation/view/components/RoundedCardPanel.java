package pe.edu.unmsm.fisi.servicedesk.presentation.view.components;

import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;

/** Panel contenedor con bordes redondeados y contorno sutil renderizado con Graphics2D. */
public class RoundedCardPanel extends JPanel {

    private final int arc;
    private Color cardBackground;
    private Color borderColor;

    public RoundedCardPanel() {
        this(new BorderLayout(8, 8));
    }

    public RoundedCardPanel(LayoutManager layout) {
        this(layout, 14, UiTheme.BG_CARD, UiTheme.BORDER_SUBTLE);
    }

    public RoundedCardPanel(LayoutManager layout, int arc, Color cardBackground, Color borderColor) {
        super(layout);
        this.arc = arc;
        this.cardBackground = cardBackground;
        this.borderColor = borderColor;
        setOpaque(false);
        setBorder(new EmptyBorder(12, 14, 12, 14));
    }

    public void setCardColors(Color background, Color border) {
        this.cardBackground = background;
        this.borderColor = border;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(cardBackground);
            g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
            g2.setColor(borderColor);
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
