package pe.edu.unmsm.fisi.servicedesk.domain.factory;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.HardwareTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;

import java.time.Instant;

/** Factoría concreta para incidencias de hardware. */
public class HardwareTicketFactory extends TicketFactory {

    @Override
    protected Ticket buildTicket(
            String id,
            String code,
            CreateTicketData data,
            PriorityLevel priority,
            Instant createdAt,
            Instant dueAt
    ) {
        return new HardwareTicket(
                id,
                code,
                data.title(),
                data.description(),
                data.requesterId(),
                data.impact(),
                data.urgency(),
                priority,
                createdAt,
                dueAt
        );
    }
}
