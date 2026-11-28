package pe.edu.unmsm.fisi.servicedesk.presentation.view.components;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;

import javax.swing.JLabel;
import javax.swing.border.EmptyBorder;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Etiqueta tipo píldora con fondo redondeado y colores semánticos. */
public class BadgeLabel extends JLabel {

    private Color pillBg;

    public BadgeLabel(String text, Color bg, Color fg) {
        super(text);
        this.pillBg = bg;
        setForeground(fg);
        setFont(UiTheme.fontBold(11f));
        setOpaque(false);
        setBorder(new EmptyBorder(3, 9, 3, 9));
    }

    public static BadgeLabel custom(String text, Color bg, Color fg) {
        return new BadgeLabel(text, bg, fg);
    }

    public static BadgeLabel priorityBadge(PriorityLevel priority) {
        return new BadgeLabel(
                UiTheme.priorityLabel(priority),
                UiTheme.priorityBg(priority),
                UiTheme.priorityColor(priority)
        );
    }

    public static BadgeLabel statusBadge(TicketStatus status) {
        return new BadgeLabel(
                UiTheme.statusLabel(status),
                UiTheme.statusBg(status),
                UiTheme.statusColor(status)
        );
    }

    public static BadgeLabel levelBadge(SupportLevel level) {
        return new BadgeLabel(
                UiTheme.levelShort(level),
                UiTheme.levelBg(level),
                UiTheme.levelColor(level)
        );
    }

    public static BadgeLabel categoryBadge(TicketCategory category) {
        return new BadgeLabel(
                UiTheme.categoryLabel(category),
                UiTheme.BG_SUBTLE,
                UiTheme.TEXT_PRIMARY
        );
    }

    public void setBadge(String text, Color bg, Color fg) {
        setText(text);
        this.pillBg = bg;
        setForeground(fg);
        revalidate();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(pillBg != null ? pillBg : UiTheme.BG_SUBTLE);
            int arc = getHeight();
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
