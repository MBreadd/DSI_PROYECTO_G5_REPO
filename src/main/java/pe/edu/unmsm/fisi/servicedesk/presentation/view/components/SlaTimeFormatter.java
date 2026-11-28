package pe.edu.unmsm.fisi.servicedesk.presentation.view.components;

import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;

import java.time.Duration;
import java.time.Instant;

/** Utilidades compartidas de formato y cálculo regresivo de SLA en vivo. */
public final class SlaTimeFormatter {

    private SlaTimeFormatter() {
    }

    public static long computeLiveRemainingSeconds(TicketDTO ticket, Instant lastSyncInstant) {
        if (ticket == null) {
            return 0L;
        }
        Instant ref = lastSyncInstant != null ? lastSyncInstant : Instant.now();
        long elapsedSinceSync = Duration.between(ref, Instant.now()).getSeconds();
        return ticket.remainingSeconds() - Math.max(0L, elapsedSinceSync);
    }

    public static String formatRemaining(TicketDTO ticket, long remainingSec) {
        if (ticket == null) {
            return "—";
        }
        if (ticket.status() == TicketStatus.RESOLVED) {
            return "Resuelto";
        }
        if (ticket.status() == TicketStatus.CLOSED) {
            return "Cerrado";
        }
        if (remainingSec <= 0) {
            return "VENCIDO (+" + formatCompactDuration(Math.abs(remainingSec)) + ")";
        }
        return formatCompactDuration(remainingSec);
    }

    public static String formatCompactDuration(long totalSeconds) {
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format("%dh %02dm %02ds", hours, minutes, seconds);
        }
        if (minutes > 0) {
            return String.format("%dm %02ds", minutes, seconds);
        }
        return seconds + "s";
    }
}
