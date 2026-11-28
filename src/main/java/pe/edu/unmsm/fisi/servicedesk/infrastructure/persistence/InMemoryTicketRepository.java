package pe.edu.unmsm.fisi.servicedesk.infrastructure.persistence;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.repositories.ITicketRepository;

import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Repositorio en memoria thread-safe para pruebas unitarias y ejecución sin base de datos física. */
public class InMemoryTicketRepository implements ITicketRepository {

    private final ConcurrentHashMap<String, Ticket> storage = new ConcurrentHashMap<>();
    private final AtomicLong sequenceGenerator = new AtomicLong(1L);

    @Override
    public void save(Ticket ticket) {
        Objects.requireNonNull(ticket, "ticket requerido");
        if (storage.putIfAbsent(ticket.getId(), ticket) != null) {
            throw new IllegalStateException("Ya existe un ticket con id " + ticket.getId());
        }
    }

    @Override
    public void update(Ticket ticket) {
        Objects.requireNonNull(ticket, "ticket requerido");
        if (storage.replace(ticket.getId(), ticket) == null) {
            throw new NoSuchElementException("No existe un ticket con id " + ticket.getId());
        }
    }

    @Override
    public Optional<Ticket> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(storage.get(id));
    }

    @Override
    public List<Ticket> findAll() {
        return storage.values().stream()
                .sorted(Comparator.comparing(Ticket::getCreatedAt).reversed())
                .toList();
    }

    @Override
    public List<Ticket> findActiveTickets() {
        return storage.values().stream()
                .filter(Ticket::isActive)
                .sorted(Comparator.comparing(Ticket::getCreatedAt).reversed())
                .toList();
    }

    @Override
    public long nextSequenceNumber() {
        return sequenceGenerator.getAndIncrement();
    }
}
