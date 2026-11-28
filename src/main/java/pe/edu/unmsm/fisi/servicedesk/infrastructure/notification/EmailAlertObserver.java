package pe.edu.unmsm.fisi.servicedesk.infrastructure.notification;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.ISlaObserver;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedDeque;

/** Observador concreto que simula el despacho SMTP de alertas SLA hacia guardias N1/N2/N3 y OGTI. */
public class EmailAlertObserver implements ISlaObserver {

    private static final int MAX_AUDIT_ENTRIES = 200;
    private final ConcurrentLinkedDeque<String> auditLog = new ConcurrentLinkedDeque<>();

    @Override
    public void onSlaBreached(SlaBreachEvent event) {
        Objects.requireNonNull(event, "event requerido");
        String primaryRecipient = resolveGuardMailbox(event.currentLevel());
        String auditEntry = String.format(
                "[SLA-SMTP] To=%s; Cc=jefatura-ogti@entidad.gob.pe | Subject=[%s] Ticket %s (%s) | Nivel=%s | Prioridad=%s | Motivo=%s | Detectado=%s",
                primaryRecipient,
                event.alertType(),
                event.ticketCode(),
                event.title(),
                event.currentLevel(),
                event.priority(),
                event.reason(),
                event.detectedAt()
        );
        System.out.println(auditEntry);
        auditLog.addLast(auditEntry);
        while (auditLog.size() > MAX_AUDIT_ENTRIES) {
            auditLog.pollFirst();
        }
    }

    public List<String> getAuditLog() {
        return List.copyOf(auditLog);
    }

    private static String resolveGuardMailbox(SupportLevel level) {
        return switch (level) {
            case LEVEL_1 -> "guardia-n1@entidad.gob.pe";
            case LEVEL_2 -> "guardia-n2@entidad.gob.pe";
            case LEVEL_3 -> "especialistas-n3@entidad.gob.pe";
        };
    }
}
