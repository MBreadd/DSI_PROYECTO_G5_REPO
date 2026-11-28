package pe.edu.unmsm.fisi.servicedesk.domain.chain;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;

import java.time.Instant;

/** Manejador terminal de Nivel 3 (Especialista / Proveedor). No realiza escalamientos adicionales. */
public class L3SupportHandler extends SupportLevelHandler {

    @Override
    protected boolean canHandle(Ticket ticket) {
        return ticket.getCurrentLevel() == SupportLevel.LEVEL_3;
    }

    @Override
    protected EscalationResult processEscalation(Ticket ticket, String reason, Instant now) {
        return new EscalationResult(
                ticket.getId(),
                ticket.getCode(),
                false,
                SupportLevel.LEVEL_3,
                SupportLevel.LEVEL_3,
                ticket.getStatus(),
                "Ticket ya se encuentra en el nivel máximo especializado (LEVEL_3 / Proveedor)",
                now
        );
    }
}
