package pe.edu.unmsm.fisi.servicedesk.application.services;

import pe.edu.unmsm.fisi.servicedesk.application.dto.CreateTicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.L1SupportHandler;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.L2SupportHandler;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.L3SupportHandler;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.SupportLevelHandler;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.CreateTicketData;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.TicketFactory;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.ISlaSubject;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaAlertType;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;
import pe.edu.unmsm.fisi.servicedesk.domain.repositories.ITicketRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Logger;

/** Servicio de aplicación que coordina el ciclo de vida de incidencias y los patrones GoF. */
public class TicketService implements ITicketService {

    private static final Logger LOGGER = Logger.getLogger(TicketService.class.getName());
    private static final String SLA_BREACH_REASON = "SLA_BREACH_TIMEOUT";

    private final ITicketRepository ticketRepository;
    private final ISlaSubject slaNotifier;
    private final SupportLevelHandler escalationChain;

    public TicketService(
            ITicketRepository ticketRepository,
            ISlaSubject slaNotifier,
            SupportLevelHandler escalationChain
    ) {
        this.ticketRepository = Objects.requireNonNull(ticketRepository, "ticketRepository requerido");
        this.slaNotifier = Objects.requireNonNull(slaNotifier, "slaNotifier requerido");
        this.escalationChain = Objects.requireNonNull(escalationChain, "escalationChain requerido");
    }

    /** Construye la cadena estándar de escalamiento jerárquico L1 -> L2 -> L3. */
    public static SupportLevelHandler buildDefaultEscalationChain() {
        SupportLevelHandler l1 = new L1SupportHandler();
        SupportLevelHandler l2 = new L2SupportHandler();
        SupportLevelHandler l3 = new L3SupportHandler();
        l1.setNext(l2).setNext(l3);
        return l1;
    }

    @Override
    public Ticket createTicket(CreateTicketDTO dto) {
        return createTicket(dto, Instant.now());
    }

    @Override
    public Ticket createTicket(CreateTicketDTO dto, Instant now) {
        if (dto == null) {
            throw new IllegalArgumentException("Los datos del ticket son obligatorios");
        }
        if (now == null) {
            throw new IllegalArgumentException("La fecha de creación es obligatoria");
        }

        String title = requireNonBlank(dto.title(), "title");
        String description = requireNonBlank(dto.description(), "description");
        String requesterId = requireNonBlank(dto.requesterId(), "requesterId");

        TicketCategory category = parseEnum(TicketCategory.class, dto.category(), "category");
        ImpactLevel impact = parseEnum(ImpactLevel.class, dto.impact(), "impact");
        UrgencyLevel urgency = parseEnum(UrgencyLevel.class, dto.urgency(), "urgency");

        CreateTicketData data = new CreateTicketData(
                title,
                description,
                category,
                impact,
                urgency,
                requesterId,
                dto.simulationSlaSeconds()
        );

        long sequenceNumber = ticketRepository.nextSequenceNumber();
        Ticket ticket = TicketFactory.forCategory(category).createTicket(data, now, sequenceNumber);
        ticketRepository.save(ticket);
        return ticket;
    }

    @Override
    public EscalationResult verifyAndEscalateTicket(String ticketId, Instant now) {
        Objects.requireNonNull(now, "now requerido");
        Ticket ticket = getTicket(ticketId);

        if (!ticket.isActive()) {
            return new EscalationResult(
                    ticket.getId(),
                    ticket.getCode(),
                    false,
                    ticket.getCurrentLevel(),
                    ticket.getCurrentLevel(),
                    ticket.getStatus(),
                    "Ticket inactivo; no requiere evaluación de SLA",
                    now
            );
        }

        boolean breachedForCurrentLevel =
                (ticket.getCurrentLevel() == SupportLevel.LEVEL_1 && ticket.isSlaBreached(now))
                || (ticket.getCurrentLevel() == SupportLevel.LEVEL_2 && ticket.isOlaBreached(now));

        if (breachedForCurrentLevel) {
            slaNotifier.notifyObservers(buildSlaEvent(ticket, SlaAlertType.BREACHED, now, SLA_BREACH_REASON));
            EscalationResult result = escalationChain.handle(ticket, SLA_BREACH_REASON, now);
            if (result.escalated()) {
                ticketRepository.update(ticket);
            }
            return result;
        }

        if (ticket.isNearSlaBreach(now)) {
            ticket.markNearBreachNotified();
            slaNotifier.notifyObservers(buildSlaEvent(ticket, SlaAlertType.NEAR_BREACH, now, "SLA_NEAR_BREACH"));
            ticketRepository.update(ticket);
            return new EscalationResult(
                    ticket.getId(),
                    ticket.getCode(),
                    false,
                    ticket.getCurrentLevel(),
                    ticket.getCurrentLevel(),
                    ticket.getStatus(),
                    "Alerta temprana de SLA emitida (NEAR_BREACH)",
                    now
            );
        }

        return new EscalationResult(
                ticket.getId(),
                ticket.getCode(),
                false,
                ticket.getCurrentLevel(),
                ticket.getCurrentLevel(),
                ticket.getStatus(),
                "SLA vigente sin cambios ni escalamiento",
                now
        );
    }

    @Override
    public List<EscalationResult> evaluateActiveTicketsSla(Instant now) {
        Objects.requireNonNull(now, "now requerido");
        List<Ticket> activeTickets = ticketRepository.findActiveTickets();
        List<EscalationResult> results = new ArrayList<>();

        for (Ticket ticket : activeTickets) {
            boolean wasNearNotified = ticket.isNearBreachNotified();
            EscalationResult result = verifyAndEscalateTicket(ticket.getId(), now);
            boolean nowNearNotified = ticketRepository.findById(ticket.getId())
                    .map(Ticket::isNearBreachNotified)
                    .orElse(wasNearNotified);

            if (result.escalated() || (!wasNearNotified && nowNearNotified)) {
                results.add(result);
            }
        }
        return List.copyOf(results);
    }

    @Override
    public Ticket takeTicket(String ticketId, String agentName) {
        Ticket ticket = getTicket(ticketId);
        ticket.takeTicket(agentName);
        ticketRepository.update(ticket);
        return ticket;
    }

    @Override
    public EscalationResult manualEscalate(String ticketId, String reason, Instant now) {
        Objects.requireNonNull(now, "now requerido");
        String validReason = requireNonBlank(reason, "reason");
        Ticket ticket = getTicket(ticketId);

        if (!ticket.isActive()) {
            throw new IllegalStateException("No se puede escalar un ticket en estado " + ticket.getStatus());
        }

        LOGGER.info(() -> "Escalamiento manual solicitado para " + ticket.getCode() + ": " + validReason);
        EscalationResult result = escalationChain.handle(ticket, validReason, now);
        if (result.escalated()) {
            ticketRepository.update(ticket);
        }
        return result;
    }

    @Override
    public Ticket resolveTicket(String ticketId, String resolutionNotes, Instant now) {
        Objects.requireNonNull(now, "now requerido");
        Ticket ticket = getTicket(ticketId);
        ticket.resolve(resolutionNotes, now);
        ticketRepository.update(ticket);
        return ticket;
    }

    @Override
    public Ticket closeTicket(String ticketId) {
        Ticket ticket = getTicket(ticketId);
        ticket.close();
        ticketRepository.update(ticket);
        return ticket;
    }

    @Override
    public Ticket reopenTicket(String ticketId) {
        Ticket ticket = getTicket(ticketId);
        ticket.reopen();
        ticketRepository.update(ticket);
        return ticket;
    }

    @Override
    public Ticket simulateSlaExpiration(String ticketId, Instant now) {
        Objects.requireNonNull(now, "now requerido");
        Ticket ticket = getTicket(ticketId);
        ticket.forceExpireAt(now.minusSeconds(1));
        ticketRepository.update(ticket);
        verifyAndEscalateTicket(ticketId, now);
        return getTicket(ticketId);
    }

    @Override
    public Ticket getTicket(String ticketId) {
        String validId = requireNonBlank(ticketId, "ticketId");
        return ticketRepository.findById(validId)
                .orElseThrow(() -> new NoSuchElementException("No se encontró el ticket con id: " + validId));
    }

    @Override
    public List<Ticket> listTickets() {
        return ticketRepository.findAll();
    }

    @Override
    public List<Ticket> listTicketsByLevel(SupportLevel level) {
        Objects.requireNonNull(level, "level requerido");
        return ticketRepository.findAll().stream()
                .filter(ticket -> ticket.getCurrentLevel() == level)
                .toList();
    }

    private SlaBreachEvent buildSlaEvent(Ticket ticket, SlaAlertType alertType, Instant detectedAt, String reason) {
        return new SlaBreachEvent(
                UUID.randomUUID().toString(),
                ticket.getId(),
                ticket.getCode(),
                ticket.getTitle(),
                ticket.getCategory(),
                ticket.getPriority(),
                ticket.getCurrentLevel(),
                alertType,
                ticket.getDueAt(),
                detectedAt,
                reason
        );
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("El campo " + fieldName + " es obligatorio");
        }
        return value.trim();
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String rawValue, String fieldName) {
        String normalized = requireNonBlank(rawValue, fieldName).toUpperCase(Locale.ROOT);
        try {
            return Enum.valueOf(enumType, normalized);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Valor inválido para " + fieldName + ": " + rawValue, ex);
        }
    }
}
