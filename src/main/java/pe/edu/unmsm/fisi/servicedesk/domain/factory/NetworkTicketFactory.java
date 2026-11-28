package pe.edu.unmsm.fisi.servicedesk.domain.factory;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.NetworkTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;

import java.time.Instant;

/** Factoría concreta para incidencias de red y comunicaciones. */
public class NetworkTicketFactory extends TicketFactory {

    @Override
    protected Ticket buildTicket(
            String id,
            String code,
            CreateTicketData data,
            PriorityLevel priority,
            Instant createdAt,
            Instant dueAt
    ) {
        return new NetworkTicket(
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
