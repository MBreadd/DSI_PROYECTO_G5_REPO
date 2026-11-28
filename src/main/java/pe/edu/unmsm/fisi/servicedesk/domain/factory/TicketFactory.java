package pe.edu.unmsm.fisi.servicedesk.domain.factory;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Creador abstracto del patrón Factory Method para instanciar tickets y calcular su SLA inicial. */
public abstract class TicketFactory {

    /** Crea un ticket aplicando la matriz de prioridad ITIL y el cálculo de SLA por categoría. */
    public Ticket createTicket(CreateTicketData data, Instant now, long sequenceNumber) {
        Objects.requireNonNull(data, "data requerido");
        Objects.requireNonNull(now, "now requerido");
        if (sequenceNumber < 0) {
            throw new IllegalArgumentException("El número de secuencia no puede ser negativo");
        }

        PriorityLevel priority = resolvePriority(data.impact(), data.urgency());
        String id = UUID.randomUUID().toString();
        String code = String.format("INC-%04d", sequenceNumber);

        Instant dueAt;
        if (data.simulationSlaSeconds() != null && data.simulationSlaSeconds() > 0) {
            dueAt = now.plusSeconds(data.simulationSlaSeconds());
        } else {
            Ticket templateTicket = buildTicket(id, code, data, priority, now, now);
            double defaultSlaHours = templateTicket.calculateDefaultSlaHours();
            Duration slaDuration = Duration.ofMinutes(Math.round(defaultSlaHours * 60));
            dueAt = now.plus(slaDuration);
        }

        return buildTicket(id, code, data, priority, now, dueAt);
    }

    protected abstract Ticket buildTicket(
            String id,
            String code,
            CreateTicketData data,
            PriorityLevel priority,
            Instant createdAt,
            Instant dueAt
    );

    /** Resuelve la prioridad contractual ITIL v4 a partir de impacto y urgencia. */
    public static PriorityLevel resolvePriority(ImpactLevel impact, UrgencyLevel urgency) {
        Objects.requireNonNull(impact, "impact requerido");
        Objects.requireNonNull(urgency, "urgency requerido");

        return switch (impact) {
            case HIGH -> switch (urgency) {
                case HIGH -> PriorityLevel.P1_CRITICAL;
                case MEDIUM -> PriorityLevel.P2_HIGH;
                case LOW -> PriorityLevel.P3_MEDIUM;
            };
            case MEDIUM -> switch (urgency) {
                case HIGH -> PriorityLevel.P2_HIGH;
                case MEDIUM -> PriorityLevel.P3_MEDIUM;
                case LOW -> PriorityLevel.P4_LOW;
            };
            case LOW -> switch (urgency) {
                case HIGH -> PriorityLevel.P3_MEDIUM;
                case MEDIUM, LOW -> PriorityLevel.P4_LOW;
            };
        };
    }

    /** Devuelve la factoría concreta correspondiente a la categoría solicitada. */
    public static TicketFactory forCategory(TicketCategory category) {
        Objects.requireNonNull(category, "category requerido");
        return switch (category) {
            case HARDWARE -> new HardwareTicketFactory();
            case SOFTWARE -> new SoftwareTicketFactory();
            case NETWORK -> new NetworkTicketFactory();
            case ACCESS -> new AccessTicketFactory();
        };
    }
}
