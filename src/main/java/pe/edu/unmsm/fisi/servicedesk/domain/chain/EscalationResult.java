package pe.edu.unmsm.fisi.servicedesk.domain.chain;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;

import java.time.Instant;

/** Resultado estructurado de la evaluación de la cadena de escalamiento. */
public record EscalationResult(
        String ticketId,
        String ticketCode,
        boolean escalated,
        SupportLevel previousLevel,
        SupportLevel newLevel,
        TicketStatus status,
        String message,
        Instant timestamp
) {
}
