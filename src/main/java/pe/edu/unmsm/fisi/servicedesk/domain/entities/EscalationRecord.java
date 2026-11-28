package pe.edu.unmsm.fisi.servicedesk.domain.entities;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;

import java.time.Instant;
import java.util.Objects;

/** Registro inmutable de una transición de escalamiento entre niveles de soporte. */
public record EscalationRecord(
        String id,
        String ticketId,
        SupportLevel fromLevel,
        SupportLevel toLevel,
        String reason,
        Instant timestamp
) {
    public EscalationRecord {
        Objects.requireNonNull(id, "id requerido");
        Objects.requireNonNull(ticketId, "ticketId requerido");
        Objects.requireNonNull(fromLevel, "fromLevel requerido");
        Objects.requireNonNull(toLevel, "toLevel requerido");
        Objects.requireNonNull(reason, "reason requerido");
        Objects.requireNonNull(timestamp, "timestamp requerido");
    }
}
