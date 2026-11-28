package pe.edu.unmsm.fisi.servicedesk.infrastructure.notification;

import pe.edu.unmsm.fisi.servicedesk.domain.observer.ISlaObserver;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedDeque;

/** Observador concreto que emite alertas de SLA en consola estándar y conserva un historial reciente. */
public class ConsoleLogObserver implements ISlaObserver {

    private static final int MAX_RECENT_LOGS = 200;
    private final ConcurrentLinkedDeque<String> recentLogs = new ConcurrentLinkedDeque<>();

    @Override
    public void onSlaBreached(SlaBreachEvent event) {
        Objects.requireNonNull(event, "event requerido");
        String formatted = String.format(
                "[SLA-CONSOLE] [%s] Ticket %s (%s) | Categoría=%s | Prioridad=%s | Nivel=%s | Vencía=%s | Detectado=%s | Motivo=%s",
                event.alertType(),
                event.ticketCode(),
                event.ticketId(),
                event.category(),
                event.priority(),
                event.currentLevel(),
                event.dueAt(),
                event.detectedAt(),
                event.reason()
        );
        System.out.println(formatted);
        recentLogs.addLast(formatted);
        while (recentLogs.size() > MAX_RECENT_LOGS) {
            recentLogs.pollFirst();
        }
    }

    public List<String> getRecentLogs() {
        return List.copyOf(recentLogs);
    }
}
