package pe.edu.unmsm.fisi.servicedesk.domain.observer;

/** Contrato de observador para canales de alerta del Service Desk (Patrón Observer). */
public interface ISlaObserver {
    void onSlaBreached(SlaBreachEvent event);
}
