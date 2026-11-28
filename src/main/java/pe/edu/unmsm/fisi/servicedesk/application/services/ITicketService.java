package pe.edu.unmsm.fisi.servicedesk.application.services;

import pe.edu.unmsm.fisi.servicedesk.application.dto.CreateTicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;

import java.time.Instant;
import java.util.List;

/** Puerto de servicio de aplicación que orquesta los casos de uso del Service Desk. */
public interface ITicketService {
    Ticket createTicket(CreateTicketDTO dto);
    Ticket createTicket(CreateTicketDTO dto, Instant now);
    EscalationResult verifyAndEscalateTicket(String ticketId, Instant now);
    List<EscalationResult> evaluateActiveTicketsSla(Instant now);
    Ticket takeTicket(String ticketId, String agentName);
    EscalationResult manualEscalate(String ticketId, String reason, Instant now);
    Ticket resolveTicket(String ticketId, String resolutionNotes, Instant now);
    Ticket closeTicket(String ticketId);
    Ticket reopenTicket(String ticketId);
    Ticket simulateSlaExpiration(String ticketId, Instant now);
    Ticket getTicket(String ticketId);
    List<Ticket> listTickets();
    List<Ticket> listTicketsByLevel(SupportLevel level);
}
