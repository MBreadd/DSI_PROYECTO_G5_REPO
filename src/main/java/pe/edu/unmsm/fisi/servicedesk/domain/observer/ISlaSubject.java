package pe.edu.unmsm.fisi.servicedesk.domain.observer;

/** Contrato de sujeto observable para suscripción y emisión de alertas de SLA. */
public interface ISlaSubject {
    void attach(ISlaObserver observer);
    void detach(ISlaObserver observer);
    void notifyObservers(SlaBreachEvent event);
}
