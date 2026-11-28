package pe.edu.unmsm.fisi.servicedesk.domain.chain;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;

import java.time.Duration;
import java.time.Instant;

/** Manejador de Nivel 1 (Mesa de Ayuda). Escala P1 directo a N3 y P2-P4 hacia N2. */
public class L1SupportHandler extends SupportLevelHandler {

    private static final Duration MIN_SIMULATION_OLA = Duration.ofSeconds(1);

    @Override
    protected boolean canHandle(Ticket ticket) {
        return ticket.getCurrentLevel() == SupportLevel.LEVEL_1;
    }

    @Override
    protected EscalationResult processEscalation(Ticket ticket, String reason, Instant now) {
        SupportLevel previousLevel = ticket.getCurrentLevel();
        SupportLevel targetLevel = (ticket.getPriority() == PriorityLevel.P1_CRITICAL)
                ? SupportLevel.LEVEL_3
                : SupportLevel.LEVEL_2;

        Duration originalSla = Duration.between(ticket.getCreatedAt(), ticket.getDueAt());
        Duration nextLevelOla = originalSla.compareTo(MIN_SIMULATION_OLA) < 0
                ? MIN_SIMULATION_OLA
                : originalSla;

        ticket.escalate(targetLevel, reason, now, nextLevelOla);

        String message = (targetLevel == SupportLevel.LEVEL_3)
                ? "Ticket P1_CRITICAL escalado directamente de LEVEL_1 a LEVEL_3"
                : "Ticket escalado de LEVEL_1 a LEVEL_2";

        return new EscalationResult(
                ticket.getId(),
                ticket.getCode(),
                true,
                previousLevel,
                ticket.getCurrentLevel(),
                ticket.getStatus(),
                message,
                now
        );
    }
}
