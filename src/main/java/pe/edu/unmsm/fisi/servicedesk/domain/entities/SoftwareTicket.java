package pe.edu.unmsm.fisi.servicedesk.domain.entities;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;

import java.time.Instant;
import java.util.List;

/** Incidencia de software institucional, sistemas administrativos y aplicaciones de escritorio. */
public class SoftwareTicket extends Ticket {

    public SoftwareTicket(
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
                TicketCategory.SOFTWARE,
                impact,
                urgency,
                priority,
                createdAt,
                dueAt
        );
    }

    public SoftwareTicket(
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
                TicketCategory.SOFTWARE,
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
            case P1_CRITICAL -> 2.0;
            case P2_HIGH -> 4.0;
            case P3_MEDIUM -> 8.0;
            case P4_LOW -> 24.0;
        };
    }

    @Override
    public String getSupportProtocol() {
        return "Análisis de logs aplicativos y excepciones, validación de versión/parches instalados "
                + "y revisión de integración con el sistema integrado institucional.";
    }
}
