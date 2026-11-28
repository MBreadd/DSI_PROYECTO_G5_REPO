package pe.edu.unmsm.fisi.servicedesk.presentation.view.components;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Tarjeta KPI con acento superior de color y métrica numérica destacada. */
public class KpiCardPanel extends JPanel {

    private final JLabel titleLabel;
    private final JLabel valueLabel;
    private Color accentColor;

    public KpiCardPanel(String title, Color accentColor) {
        this.accentColor = accentColor != null ? accentColor : UiTheme.COLOR_INFO;
        setLayout(new BorderLayout(2, 4));
        setOpaque(false);
        setBorder(new EmptyBorder(10, 14, 10, 14));
        setPreferredSize(new Dimension(150, 72));

        this.valueLabel = new JLabel("0");
        this.valueLabel.setFont(UiTheme.fontBold(22f));
        this.valueLabel.setForeground(UiTheme.TEXT_PRIMARY);

        this.titleLabel = new JLabel(title);
        this.titleLabel.setFont(UiTheme.fontSmall());
        this.titleLabel.setForeground(UiTheme.TEXT_MUTED);

        add(valueLabel, BorderLayout.CENTER);
        add(titleLabel, BorderLayout.SOUTH);
    }

    public void setValue(String value) {
        valueLabel.setText(value);
    }

    public void setTitleText(String title) {
        titleLabel.setText(title);
    }

    public void setAccentColor(Color accentColor) {
        this.accentColor = accentColor != null ? accentColor : UiTheme.COLOR_INFO;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(UiTheme.BG_CARD);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 12, 12);

            g2.setColor(accentColor);
            g2.fillRoundRect(1, 1, w - 3, 5, 6, 6);

            g2.setColor(UiTheme.BORDER_SUBTLE);
            g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
