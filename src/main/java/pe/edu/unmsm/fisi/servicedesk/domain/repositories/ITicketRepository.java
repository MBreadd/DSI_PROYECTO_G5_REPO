package pe.edu.unmsm.fisi.servicedesk.domain.repositories;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;

import java.util.List;
import java.util.Optional;

/** Puerto de persistencia de tickets del dominio. */
public interface ITicketRepository {
    void save(Ticket ticket);
    void update(Ticket ticket);
    Optional<Ticket> findById(String id);
    List<Ticket> findAll();
    List<Ticket> findActiveTickets();
    long nextSequenceNumber();
}
