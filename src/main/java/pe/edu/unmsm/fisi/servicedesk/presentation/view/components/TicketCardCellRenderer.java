package pe.edu.unmsm.fisi.servicedesk.presentation.view.components;

import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.Instant;
import java.util.function.Supplier;

/** Renderizador de tarjetas estilo IT Simulator para colas de tickets en JList. */
public class TicketCardCellRenderer implements ListCellRenderer<TicketDTO> {

    private final Supplier<Instant> lastSyncSupplier;

    public TicketCardCellRenderer(Supplier<Instant> lastSyncSupplier) {
        this.lastSyncSupplier = lastSyncSupplier;
    }

    @Override
    public Component getListCellRendererComponent(
            JList<? extends TicketDTO> list,
            TicketDTO ticket,
            int index,
            boolean isSelected,
            boolean cellHasFocus
    ) {
        CardItemPanel card = new CardItemPanel(ticket, isSelected);
        if (ticket == null) {
            return card;
        }

        // Fila 1: Código + Nivel + Estado
        JPanel topRow = new JPanel(new BorderLayout(6, 0));
        topRow.setOpaque(false);

        JLabel codeLabel = new JLabel(ticket.code() + " · " + UiTheme.categoryLabel(ticket.category()));
        codeLabel.setFont(UiTheme.fontBold(12f));
        codeLabel.setForeground(UiTheme.TEXT_MUTED);

        JPanel rightPills = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightPills.setOpaque(false);
        rightPills.add(BadgeLabel.levelBadge(ticket.currentLevel()));
        rightPills.add(BadgeLabel.statusBadge(ticket.status()));

        topRow.add(codeLabel, BorderLayout.WEST);
        topRow.add(rightPills, BorderLayout.EAST);

        // Fila 2: Título
        JLabel titleLabel = new JLabel(truncate(ticket.title(), 44));
        titleLabel.setFont(UiTheme.fontBold(13.5f));
        titleLabel.setForeground(UiTheme.TEXT_PRIMARY);
        titleLabel.setBorder(new EmptyBorder(4, 0, 4, 0));

        // Fila 3: Prioridad + Solicitante/Agente + SLA restante
        JPanel bottomRow = new JPanel(new BorderLayout(6, 0));
        bottomRow.setOpaque(false);

        JPanel leftBottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        leftBottom.setOpaque(false);
        leftBottom.add(BadgeLabel.priorityBadge(ticket.priority()));

        String ownerText = ticket.assignedAgent() != null
                ? "Agente: " + ticket.assignedAgent()
                : "Solicita: " + ticket.requesterId();
        JLabel ownerLabel = new JLabel(truncate(ownerText, 24));
        ownerLabel.setFont(UiTheme.fontSmall());
        ownerLabel.setForeground(UiTheme.TEXT_MUTED);
        leftBottom.add(ownerLabel);

        long remaining = SlaTimeFormatter.computeLiveRemainingSeconds(ticket, lastSyncSupplier.get());
        JLabel slaLabel = new JLabel(SlaTimeFormatter.formatRemaining(ticket, remaining));
        slaLabel.setFont(UiTheme.fontBold(11.5f));
        if (ticket.status() == TicketStatus.RESOLVED || ticket.status() == TicketStatus.CLOSED) {
            slaLabel.setForeground(UiTheme.COLOR_SUCCESS);
        } else if (remaining <= 0) {
            slaLabel.setForeground(UiTheme.COLOR_DANGER);
        } else {
            slaLabel.setForeground(UiTheme.COLOR_SUCCESS);
        }

        bottomRow.add(leftBottom, BorderLayout.WEST);
        bottomRow.add(slaLabel, BorderLayout.EAST);

        JPanel inner = new JPanel();
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        inner.setOpaque(false);
        topRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        inner.add(topRow);
        inner.add(titleLabel);
        inner.add(Box.createVerticalStrut(2));
        inner.add(bottomRow);

        card.add(inner, BorderLayout.CENTER);
        return card;
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    private static final class CardItemPanel extends JPanel {
        private final Color stripeColor;
        private final boolean selected;
        private final boolean escalated;

        private CardItemPanel(TicketDTO ticket, boolean selected) {
            this.stripeColor = ticket != null ? UiTheme.priorityColor(ticket.priority()) : UiTheme.BORDER_SUBTLE;
            this.selected = selected;
            this.escalated = ticket != null && ticket.status() == TicketStatus.ESCALATED;
            setLayout(new BorderLayout());
            setOpaque(false);
            setBorder(new EmptyBorder(10, 14, 10, 12));
            setPreferredSize(new Dimension(320, 96));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth() - 4;
                int h = getHeight() - 6;
                int x = 2;
                int y = 2;

                Color bg = selected
                        ? new Color(239, 246, 255)
                        : escalated ? new Color(255, 251, 235) : UiTheme.BG_CARD;
                g2.setColor(bg);
                g2.fillRoundRect(x, y, w, h, 12, 12);

                // Franja lateral de prioridad
                g2.setColor(stripeColor);
                g2.fillRoundRect(x, y + 4, 5, h - 8, 5, 5);

                g2.setColor(selected ? UiTheme.COLOR_INFO : UiTheme.BORDER_SUBTLE);
                g2.setStroke(new BasicStroke(selected ? 1.8f : 1f));
                g2.drawRoundRect(x, y, w, h, 12, 12);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}
