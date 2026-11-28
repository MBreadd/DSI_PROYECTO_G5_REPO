package pe.edu.unmsm.fisi.servicedesk.domain.observer;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;

import java.time.Instant;

/** Evento inmutable emitido por SlaBreachNotifier cuando un SLA está por vencer o ha expirado. */
public record SlaBreachEvent(
        String eventId,
        String ticketId,
        String ticketCode,
        String title,
        TicketCategory category,
        PriorityLevel priority,
        SupportLevel currentLevel,
        SlaAlertType alertType,
        Instant dueAt,
        Instant detectedAt,
        String reason
) {
}
