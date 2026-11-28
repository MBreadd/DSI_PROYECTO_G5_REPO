package pe.edu.unmsm.fisi.servicedesk.application.dto;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.EscalationRecord;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** DTO de salida serializable por red TCP hacia clientes Swing. */
public record TicketDTO(
        String id,
        String code,
        String title,
        String description,
        String requesterId,
        TicketCategory category,
        ImpactLevel impact,
        UrgencyLevel urgency,
        PriorityLevel priority,
        TicketStatus status,
        SupportLevel currentLevel,
        String assignedAgent,
        String resolutionNotes,
        Instant createdAt,
        Instant dueAt,
        Instant olaDueAt,
        Instant resolvedAt,
        boolean slaBreached,
        long remainingSeconds,
        String supportProtocol,
        List<EscalationRecord> escalationHistory
) {
    public static TicketDTO fromEntity(Ticket ticket, Instant now) {
        boolean breached = ticket.isSlaBreached(now);
        long remaining = Duration.between(now, ticket.getDueAt()).getSeconds();
        return new TicketDTO(
                ticket.getId(),
                ticket.getCode(),
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getRequesterId(),
                ticket.getCategory(),
                ticket.getImpact(),
                ticket.getUrgency(),
                ticket.getPriority(),
                ticket.getStatus(),
                ticket.getCurrentLevel(),
                ticket.getAssignedAgent(),
                ticket.getResolutionNotes(),
                ticket.getCreatedAt(),
                ticket.getDueAt(),
                ticket.getOlaDueAt(),
                ticket.getResolvedAt(),
                breached,
                remaining,
                ticket.getSupportProtocol(),
                ticket.getEscalationHistory()
        );
    }
}
