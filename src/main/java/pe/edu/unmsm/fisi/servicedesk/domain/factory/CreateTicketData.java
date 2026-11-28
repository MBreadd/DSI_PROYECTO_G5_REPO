package pe.edu.unmsm.fisi.servicedesk.domain.factory;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;

/** Datos validados para instanciar un ticket mediante TicketFactory. */
public record CreateTicketData(
        String title,
        String description,
        TicketCategory category,
        ImpactLevel impact,
        UrgencyLevel urgency,
        String requesterId,
        Long simulationSlaSeconds
) {
}
