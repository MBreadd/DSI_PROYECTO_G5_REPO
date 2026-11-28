package pe.edu.unmsm.fisi.servicedesk.domain.entities;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;

import java.time.Instant;
import java.util.List;

/** Incidencia de identidad institucional, credenciales, directorio activo y permisos RBAC. */
public class AccessTicket extends Ticket {

    public AccessTicket(
            String id,
            String code,
            String title,
            String description,
            String requesterId,
            ImpactLevel impact,
            UrgencyLevel urgency,
            PriorityLevel priority,
            Instant createdAt,
            Instant dueAt
    ) {
        super(
                id,
                code,
                title,
                description,
                requesterId,
                TicketCategory.ACCESS,
                impact,
                urgency,
                priority,
                createdAt,
                dueAt
        );
    }

    public AccessTicket(
            String id,
            String code,
            String title,
            String description,
            String requesterId,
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
            boolean nearBreachNotified,
            List<EscalationRecord> escalationHistory
    ) {
        super(
                id,
                code,
                title,
                description,
                requesterId,
                TicketCategory.ACCESS,
                impact,
                urgency,
                priority,
                status,
                currentLevel,
                assignedAgent,
                resolutionNotes,
                createdAt,
                dueAt,
                olaDueAt,
                resolvedAt,
                nearBreachNotified,
                escalationHistory
        );
    }

    @Override
    public double calculateDefaultSlaHours() {
        return switch (getPriority()) {
            case P1_CRITICAL -> 1.0;
            case P2_HIGH -> 2.0;
            case P3_MEDIUM -> 4.0;
            case P4_LOW -> 12.0;
        };
    }

    @Override
    public String getSupportProtocol() {
        return "Verificación de identidad institucional del solicitante, desbloqueo o rotación de credenciales "
                + "y auditoría de roles y permisos RBAC en directorio activo.";
    }
}
