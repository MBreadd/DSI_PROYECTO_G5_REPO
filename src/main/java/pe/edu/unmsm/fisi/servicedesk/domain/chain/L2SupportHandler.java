package pe.edu.unmsm.fisi.servicedesk.domain.chain;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;

import java.time.Duration;
import java.time.Instant;

/** Manejador de Nivel 2 (Soporte Técnico Especializado). Escala incidencias hacia Nivel 3. */
public class L2SupportHandler extends SupportLevelHandler {

    private static final Duration MIN_SIMULATION_OLA = Duration.ofSeconds(1);

    @Override
    protected boolean canHandle(Ticket ticket) {
        return ticket.getCurrentLevel() == SupportLevel.LEVEL_2;
    }

    @Override
    protected EscalationResult processEscalation(Ticket ticket, String reason, Instant now) {
        SupportLevel previousLevel = ticket.getCurrentLevel();
        Duration originalSla = Duration.between(ticket.getCreatedAt(), ticket.getDueAt());
        Duration nextLevelOla = originalSla.compareTo(MIN_SIMULATION_OLA) < 0
                ? MIN_SIMULATION_OLA
                : originalSla;

        ticket.escalate(SupportLevel.LEVEL_3, reason, now, nextLevelOla);

        return new EscalationResult(
                ticket.getId(),
                ticket.getCode(),
                true,
                previousLevel,
                ticket.getCurrentLevel(),
                ticket.getStatus(),
                "Ticket escalado de LEVEL_2 a LEVEL_3",
                now
        );
    }
}
