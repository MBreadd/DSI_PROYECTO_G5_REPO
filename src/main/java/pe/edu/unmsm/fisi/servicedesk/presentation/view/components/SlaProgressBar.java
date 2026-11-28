package pe.edu.unmsm.fisi.servicedesk.presentation.view.components;

import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.Duration;
import java.time.Instant;

/** Barra visual de progreso SLA en vivo (verde -> ámbar -> rojo). */
public class SlaProgressBar extends JComponent {

    private double progressRatio = 0.0;
    private Color fillColor = UiTheme.COLOR_SUCCESS;
    private String labelText = "Seleccione una incidencia para ver el estado del SLA";

    public SlaProgressBar() {
        setPreferredSize(new Dimension(320, 28));
        setMinimumSize(new Dimension(200, 28));
    }

    public void clear() {
        this.progressRatio = 0.0;
        this.fillColor = UiTheme.BORDER_SUBTLE;
        this.labelText = "Sin incidencia seleccionada";
        repaint();
    }

    public void updateState(TicketDTO ticket, Instant lastSyncInstant) {
        if (ticket == null) {
            clear();
            return;
        }
        if (ticket.status() == TicketStatus.RESOLVED || ticket.status() == TicketStatus.CLOSED) {
            this.progressRatio = 1.0;
            this.fillColor = UiTheme.COLOR_SUCCESS;
            this.labelText = "SLA cumplido · Ticket " + UiTheme.statusLabel(ticket.status());
            repaint();
            return;
        }

        long totalSec = Math.max(1L, Duration.between(ticket.createdAt(), ticket.dueAt()).getSeconds());
        long remainingSec = SlaTimeFormatter.computeLiveRemainingSeconds(ticket, lastSyncInstant);
        long elapsedSec = totalSec - remainingSec;

        if (remainingSec <= 0) {
            this.progressRatio = 1.0;
            this.fillColor = UiTheme.COLOR_DANGER;
            this.labelText = "SLA VENCIDO (+" + SlaTimeFormatter.formatCompactDuration(Math.abs(remainingSec)) + ")";
        } else {
            double consumed = Math.max(0.0, Math.min(1.0, (double) elapsedSec / (double) totalSec));
            this.progressRatio = 1.0 - consumed;
            double alertRatio = ticket.priority() != null ? ticket.priority().getAlertThresholdRatio() : 0.75;
            if (consumed >= alertRatio) {
                this.fillColor = UiTheme.COLOR_WARNING;
            } else {
                this.fillColor = UiTheme.COLOR_SUCCESS;
            }
            int pctLeft = (int) Math.max(0, Math.min(100, Math.round(this.progressRatio * 100)));
            this.labelText = "SLA restante: " + SlaTimeFormatter.formatCompactDuration(remainingSec)
                    + " (" + pctLeft + "%)";
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            int arc = 12;

            g2.setColor(UiTheme.BG_SUBTLE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);

            int fillWidth = (int) Math.round((w - 2) * Math.max(0.0, Math.min(1.0, progressRatio)));
            if (fillWidth > 0) {
                g2.setColor(fillColor);
                g2.fillRoundRect(1, 1, Math.max(arc, fillWidth), h - 2, arc, arc);
            }

            g2.setColor(UiTheme.BORDER_SUBTLE);
            g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);

            g2.setFont(UiTheme.fontBold(12f));
            FontMetrics fm = g2.getFontMetrics();
            int textX = 12;
            int textY = (h - fm.getHeight()) / 2 + fm.getAscent();

            Color textColor = (progressRatio > 0.35 && fillColor != UiTheme.BORDER_SUBTLE)
                    ? Color.WHITE
                    : UiTheme.TEXT_PRIMARY;
            g2.setColor(textColor);
            g2.drawString(labelText, textX, textY);
        } finally {
            g2.dispose();
        }
    }
}
