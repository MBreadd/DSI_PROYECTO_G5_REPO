package pe.edu.unmsm.fisi.servicedesk.domain.chain;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;

import java.time.Instant;
import java.util.Objects;

/** Manejador base del patrón Chain of Responsibility para escalamiento jerárquico N1 -> N2 -> N3. */
public abstract class SupportLevelHandler {

    protected SupportLevelHandler nextHandler;

    public SupportLevelHandler setNext(SupportLevelHandler handler) {
        this.nextHandler = handler;
        return handler;
    }

    public final EscalationResult handle(Ticket ticket, String reason, Instant now) {
        Objects.requireNonNull(ticket, "ticket requerido");
        Objects.requireNonNull(now, "now requerido");
        if (canHandle(ticket)) {
            return processEscalation(ticket, reason, now);
        }
        if (nextHandler != null) {
            return nextHandler.handle(ticket, reason, now);
        }
        return new EscalationResult(
                ticket.getId(),
                ticket.getCode(),
                false,
                ticket.getCurrentLevel(),
                ticket.getCurrentLevel(),
                ticket.getStatus(),
                "No existe un manejador configurado para el nivel " + ticket.getCurrentLevel(),
                now
        );
    }

    protected abstract boolean canHandle(Ticket ticket);

    protected abstract EscalationResult processEscalation(Ticket ticket, String reason, Instant now);
}
