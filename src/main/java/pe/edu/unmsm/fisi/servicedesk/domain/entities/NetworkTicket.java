package pe.edu.unmsm.fisi.servicedesk.domain.entities;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;

import java.time.Instant;
import java.util.List;

/** Incidencia de red, enlaces de comunicaciones, VLAN, firewall y conectividad. */
public class NetworkTicket extends Ticket {

    public NetworkTicket(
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
                TicketCategory.NETWORK,
                impact,
                urgency,
                priority,
                createdAt,
                dueAt
        );
    }

    public NetworkTicket(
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
                TicketCategory.NETWORK,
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
            case P1_CRITICAL -> 1.5;
            case P2_HIGH -> 3.0;
            case P3_MEDIUM -> 6.0;
            case P4_LOW -> 16.0;
        };
    }

    @Override
    public String getSupportProtocol() {
        return "Revisión de enlace físico LAN/WLAN, validación de direccionamiento IP/DHCP/DNS, "
                + "segmentación VLAN, reglas de firewall y pruebas de conectividad.";
    }
}
