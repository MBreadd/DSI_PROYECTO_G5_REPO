package pe.edu.unmsm.fisi.servicedesk.domain.entities;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Entidad raíz de dominio que encapsula el estado, SLA e historial de escalamiento de una incidencia. */
public abstract class Ticket {

    private final String id;
    private final String code;
    private final String title;
    private final String description;
    private final String requesterId;
    private final TicketCategory category;
    private final ImpactLevel impact;
    private final UrgencyLevel urgency;
    private final PriorityLevel priority;
    private final Instant createdAt;
    private Instant dueAt;
    private Instant olaDueAt;
    private TicketStatus status;
    private SupportLevel currentLevel;
    private String assignedAgent;
    private String resolutionNotes;
    private Instant resolvedAt;
    private boolean nearBreachNotified;
    private final List<EscalationRecord> escalationHistory;

    protected Ticket(
            String id,
            String code,
            String title,
            String description,
            String requesterId,
            TicketCategory category,
            ImpactLevel impact,
            UrgencyLevel urgency,
            PriorityLevel priority,
            Instant createdAt,
            Instant dueAt
    ) {
        this(
                id,
                code,
                title,
                description,
                requesterId,
                category,
                impact,
                urgency,
                priority,
                TicketStatus.OPEN,
                SupportLevel.LEVEL_1,
                null,
                null,
                createdAt,
                dueAt,
                dueAt,
                null,
                false,
                List.of()
        );
    }

    protected Ticket(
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
            boolean nearBreachNotified,
            List<EscalationRecord> escalationHistory
    ) {
        this.id = Objects.requireNonNull(id, "id requerido");
        this.code = Objects.requireNonNull(code, "code requerido");
        this.title = Objects.requireNonNull(title, "title requerido");
        this.description = Objects.requireNonNull(description, "description requerido");
        this.requesterId = Objects.requireNonNull(requesterId, "requesterId requerido");
        this.category = Objects.requireNonNull(category, "category requerido");
        this.impact = Objects.requireNonNull(impact, "impact requerido");
        this.urgency = Objects.requireNonNull(urgency, "urgency requerido");
        this.priority = Objects.requireNonNull(priority, "priority requerido");
        this.status = Objects.requireNonNull(status, "status requerido");
        this.currentLevel = Objects.requireNonNull(currentLevel, "currentLevel requerido");
        this.assignedAgent = assignedAgent;
        this.resolutionNotes = resolutionNotes;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt requerido");
        this.dueAt = Objects.requireNonNull(dueAt, "dueAt requerido");
        this.olaDueAt = Objects.requireNonNull(olaDueAt, "olaDueAt requerido");
        this.resolvedAt = resolvedAt;
        this.nearBreachNotified = nearBreachNotified;
        this.escalationHistory = new ArrayList<>(escalationHistory != null ? escalationHistory : List.of());
    }

    /** Calcula las horas SLA por defecto propias de la categoría de incidencia. */
    public abstract double calculateDefaultSlaHours();

    /** Retorna el protocolo de atención técnica propio de la categoría. */
    public abstract String getSupportProtocol();

    /** Evalúa estrictamente si el tiempo actual sobrepasa la fecha límite contractual (now > dueAt). */
    public boolean isSlaBreached(Instant currentTime) {
        Objects.requireNonNull(currentTime, "currentTime requerido");
        return currentTime.isAfter(dueAt);
    }

    /** Evalúa si el tiempo operativo del nivel actual (OLA) ha expirado. */
    public boolean isOlaBreached(Instant currentTime) {
        Objects.requireNonNull(currentTime, "currentTime requerido");
        return currentTime.isAfter(olaDueAt);
    }

    /** Indica si el ticket ha alcanzado el umbral de alerta temprana sin haber vencido aún. */
    public boolean isNearSlaBreach(Instant currentTime) {
        Objects.requireNonNull(currentTime, "currentTime requerido");
        if (!isActive() || nearBreachNotified || isSlaBreached(currentTime)) {
            return false;
        }
        long totalMillis = Duration.between(createdAt, dueAt).toMillis();
        if (totalMillis <= 0) {
            return false;
        }
        long elapsedMillis = Duration.between(createdAt, currentTime).toMillis();
        return elapsedMillis >= Math.round(totalMillis * priority.getAlertThresholdRatio());
    }

    public boolean isActive() {
        return status != TicketStatus.RESOLVED && status != TicketStatus.CLOSED;
    }

    public void markNearBreachNotified() {
        this.nearBreachNotified = true;
    }

    public void takeTicket(String agentName) {
        if (agentName == null || agentName.isBlank()) {
            throw new IllegalArgumentException("El nombre del agente no puede estar vacío");
        }
        if (!isActive()) {
            throw new IllegalStateException("No se puede tomar un ticket en estado " + status);
        }
        this.assignedAgent = agentName.trim();
        this.status = TicketStatus.IN_PROGRESS;
    }

    public void escalate(SupportLevel targetLevel, String reason, Instant timestamp, Duration nextLevelOla) {
        Objects.requireNonNull(targetLevel, "targetLevel requerido");
        Objects.requireNonNull(timestamp, "timestamp requerido");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("El motivo de escalamiento es obligatorio");
        }
        if (!isActive()) {
            throw new IllegalStateException("No se puede escalar un ticket en estado " + status);
        }
        SupportLevel previous = this.currentLevel;
        this.currentLevel = targetLevel;
        this.status = TicketStatus.ESCALATED;
        this.assignedAgent = null;
        if (nextLevelOla != null && !nextLevelOla.isNegative() && !nextLevelOla.isZero()) {
            this.olaDueAt = timestamp.plus(nextLevelOla);
        } else {
            this.olaDueAt = timestamp;
        }
        this.escalationHistory.add(new EscalationRecord(
                UUID.randomUUID().toString(),
                this.id,
                previous,
                targetLevel,
                reason.trim(),
                timestamp
        ));
    }

    public void resolve(String notes, Instant timestamp) {
        Objects.requireNonNull(timestamp, "timestamp requerido");
        if (notes == null || notes.isBlank()) {
            throw new IllegalArgumentException("Las notas de resolución son obligatorias");
        }
        if (status == TicketStatus.CLOSED) {
            throw new IllegalStateException("Un ticket cerrado no puede resolverse nuevamente");
        }
        this.resolutionNotes = notes.trim();
        this.resolvedAt = timestamp;
        this.status = TicketStatus.RESOLVED;
    }

    public void close() {
        if (status != TicketStatus.RESOLVED) {
            throw new IllegalStateException("Solo se puede cerrar un ticket en estado RESOLVED");
        }
        this.status = TicketStatus.CLOSED;
    }

    public void reopen() {
        if (status != TicketStatus.RESOLVED) {
            throw new IllegalStateException("Solo se puede reabrir un ticket en estado RESOLVED");
        }
        this.status = TicketStatus.IN_PROGRESS;
        this.resolvedAt = null;
    }

    /** Ajusta la fecha de vencimiento para simular expiración inmediata en demos controladas. */
    public void forceExpireAt(Instant expiredInstant) {
        Objects.requireNonNull(expiredInstant, "expiredInstant requerido");
        this.dueAt = expiredInstant;
        this.olaDueAt = expiredInstant;
    }

    public String getId() { return id; }
    public String getCode() { return code; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getRequesterId() { return requesterId; }
    public TicketCategory getCategory() { return category; }
    public ImpactLevel getImpact() { return impact; }
    public UrgencyLevel getUrgency() { return urgency; }
    public PriorityLevel getPriority() { return priority; }
    public TicketStatus getStatus() { return status; }
    public SupportLevel getCurrentLevel() { return currentLevel; }
    public String getAssignedAgent() { return assignedAgent; }
    public String getResolutionNotes() { return resolutionNotes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDueAt() { return dueAt; }
    public Instant getOlaDueAt() { return olaDueAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public boolean isNearBreachNotified() { return nearBreachNotified; }
    public List<EscalationRecord> getEscalationHistory() {
        return Collections.unmodifiableList(escalationHistory);
    }
}
